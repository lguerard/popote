"""Choix entre Parakeet et Whisper (les modèles eux-mêmes sont remplacés)."""
import asyncio

import pytest

from app.services import parakeet, video_service


class _FakeParakeet:
    def recognize(self, segment, sample_rate):
        assert sample_rate == parakeet.SAMPLE_RATE
        return segment


def _models(monkeypatch, segments, language=("fr", 0.98)):
    monkeypatch.setattr(parakeet, "_speech_segments", lambda path: segments)
    monkeypatch.setattr(parakeet, "_load", lambda: (_FakeParakeet(), object()))
    monkeypatch.setattr(parakeet, "_detect_language", lambda detector, s: language)
    monkeypatch.setattr(parakeet, "_schedule_unload", lambda: None)


def test_segments_are_joined(monkeypatch):
    _models(monkeypatch, ["Mélangez la farine.", " ", "Enfournez dix minutes. "])
    assert parakeet.transcribe("a.m4a") == "Mélangez la farine. Enfournez dix minutes."


def test_no_speech_does_not_even_load_the_model(monkeypatch):
    _models(monkeypatch, [])
    monkeypatch.setattr(parakeet, "_load", lambda: pytest.fail("modèle chargé pour rien"))
    assert parakeet.transcribe("a.m4a") == ""


@pytest.mark.parametrize("language, expected", [
    (("ja", 0.9), None),  # hors de sa liste : à Whisper
    (("ja", 0.3), "texte"),  # détection hésitante : on tente quand même
    (("it", 0.9), "texte"),
])
def test_unknown_languages_are_left_to_whisper(monkeypatch, language, expected):
    _models(monkeypatch, ["texte"], language)
    assert parakeet.transcribe("a.m4a") == expected


def _run(monkeypatch, parakeet_result, engine="parakeet"):
    calls = []

    def fake_parakeet(path):
        calls.append("parakeet")
        if isinstance(parakeet_result, Exception):
            raise parakeet_result
        return parakeet_result

    async def free_gpu():
        calls.append("gpu")

    monkeypatch.setattr(video_service.settings, "transcription_engine", engine)
    monkeypatch.setattr(video_service, "_download_audio", lambda url, folder: "audio.m4a")
    monkeypatch.setattr(parakeet, "transcribe", fake_parakeet)
    monkeypatch.setattr(video_service, "_free_gpu_for_whisper", free_gpu)
    monkeypatch.setattr(video_service, "_transcribe", lambda path: calls.append("whisper") or "par whisper")
    return asyncio.run(video_service._download_and_transcribe("https://x")), calls


def test_parakeet_leaves_the_gpu_alone(monkeypatch):
    assert _run(monkeypatch, "bonjour") == ("bonjour", ["parakeet"])
    assert _run(monkeypatch, "") == ("", ["parakeet"])  # musique seule : inutile d'insister


@pytest.mark.parametrize("result", [None, RuntimeError("modèle introuvable")])
def test_whisper_takes_over(monkeypatch, result):
    assert _run(monkeypatch, result) == ("par whisper", ["parakeet", "gpu", "whisper"])


def test_whisper_only(monkeypatch):
    assert _run(monkeypatch, "bonjour", engine="whisper") == ("par whisper", ["gpu", "whisper"])


def test_model_is_released_when_idle(monkeypatch):
    monkeypatch.setattr(parakeet, "_models", ("parakeet", "langue"))
    monkeypatch.setattr(parakeet.settings, "whisper_idle_unload_seconds", 300)
    parakeet._schedule_unload()
    timer = parakeet._unload_timer
    assert timer.interval == 300 and parakeet._models is not None
    assert parakeet._load() == ("parakeet", "langue")  # réutilisé : délai annulé
    assert timer.finished.is_set()
    monkeypatch.setattr(parakeet.settings, "whisper_idle_unload_seconds", 0)
    parakeet._schedule_unload()
    assert parakeet._models is None
