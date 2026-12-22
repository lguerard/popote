"""Transcription par NVIDIA Parakeet TDT v3, sur processeur.

Moins d'erreurs que Whisper large-v3 en français d'après NVIDIA (5,2 % de
mots faux contre 6,3 % sur FLEURS, arXiv 2509.14128). En 8 bits, il tourne
~20 fois plus vite que le temps réel sur 4 cœurs, sans carte graphique : Ollama garde la VRAM
et n'a pas à recharger son modèle après chaque vidéo.

Il ne connaît que 25 langues européennes et n'annonce jamais celle qu'il
croit entendre : sur du japonais, il rend du charabia. La langue est donc
détectée d'abord ; hors de sa liste, `transcribe` rend None et l'appelant
passe à Whisper (voir video_service).
"""
import gc
import logging
import threading

from ..config import settings

logger = logging.getLogger(__name__)

MODEL = "nemo-parakeet-tdt-0.6b-v3"
SAMPLE_RATE = 16000
# Au-delà d'une vingtaine de secondes, la mémoire de l'encodeur explose :
# l'audio est coupé sur les silences.
MAX_SEGMENT_SECONDS = 20

LANGUAGES = frozenset(
    "bg cs da de el en es et fi fr hr hu it lt lv mt nl pl pt ro ru sk sl sv uk".split()
)
# Whisper le plus petit (~75 Mo) : une seule passe, pour la langue seulement.
_LANGUAGE_MODEL = "tiny"
# Sous ce seuil, le détecteur hésite (musique, accent) : on tente Parakeet.
_LANGUAGE_CONFIDENCE = 0.5

_models = None
_lock = threading.Lock()
_unload_timer: threading.Timer | None = None


def _load():
    """(Parakeet, détecteur de langue), gardés en mémoire entre deux vidéos rapprochées."""
    global _models
    with _lock:
        _cancel_unload()
        if _models is None:
            import onnx_asr
            from faster_whisper import WhisperModel

            _models = (
                onnx_asr.load_model(MODEL, quantization="int8", providers=["CPUExecutionProvider"]),
                WhisperModel(_LANGUAGE_MODEL, device="cpu", compute_type="int8"),
            )
        return _models


def _cancel_unload() -> None:
    global _unload_timer
    if _unload_timer is not None:
        _unload_timer.cancel()
        _unload_timer = None


def _release() -> None:
    global _models
    with _lock:
        _cancel_unload()
        if _models is None:
            return
        _models = None
    gc.collect()
    logger.info("Parakeet libéré (inutilisé)")


def _schedule_unload() -> None:
    """Rend la RAM après WHISPER_IDLE_UNLOAD_SECONDS sans vidéo (0 = tout de suite)."""
    global _unload_timer
    delay = settings.whisper_idle_unload_seconds
    if delay <= 0:
        _release()
        return
    with _lock:
        _cancel_unload()
        _unload_timer = threading.Timer(delay, _release)
        _unload_timer.daemon = True
        _unload_timer.start()


def _speech_segments(audio_file: str) -> list:
    """Passages parlés (16 kHz), sans la musique ni les silences, 20 s au plus chacun."""
    from faster_whisper.audio import decode_audio
    from faster_whisper.vad import VadOptions, get_speech_timestamps

    audio = decode_audio(audio_file, sampling_rate=SAMPLE_RATE)
    spans = get_speech_timestamps(audio, VadOptions(max_speech_duration_s=MAX_SEGMENT_SECONDS))
    return [audio[span["start"]:span["end"]] for span in spans]


def _detect_language(detector, segments: list) -> tuple[str, float]:
    import numpy as np

    # 30 s de parole suffisent, c'est la fenêtre de Whisper.
    language, confidence, _ = detector.detect_language(np.concatenate(segments[:4]))
    return language, confidence


def transcribe(audio_file: str) -> str | None:
    """Texte parlé, « » s'il n'y a pas de parole, None si Parakeet ne connaît pas la langue."""
    segments = _speech_segments(audio_file)
    if not segments:
        logger.info("Aucune parole détectée dans %s", audio_file)
        return ""
    model, detector = _load()
    try:
        language, confidence = _detect_language(detector, segments)
        if language not in LANGUAGES and confidence >= _LANGUAGE_CONFIDENCE:
            logger.info("Langue « %s » (%.0f %%) inconnue de Parakeet", language, confidence * 100)
            return None
        texts = (model.recognize(segment, sample_rate=SAMPLE_RATE) for segment in segments)
        return " ".join(text.strip() for text in texts if text.strip())
    finally:
        del model, detector
        _schedule_unload()
