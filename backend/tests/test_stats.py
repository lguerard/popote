"""« Mon année en cuisine »."""

import uuid
from datetime import date, datetime, timedelta, timezone

from banc import essai


def test_my_year():
    async def scenario(b):
        from app.models.cook_log import CookLog

        vieux = datetime.now(timezone.utc) - timedelta(days=200)
        curry = await b.recette("Curry", category="plat", rating=4, cooked_count=3)
        soupe = await b.recette("Soupe", category="soupe", rating=5, cooked_count=2)
        await b.recette("Tarte oubliée", created_at=vieux)
        await b.recette("Tarte récente")
        await b.recette("Oubliée de Bob", nom="bob", created_at=vieux)

        def log(recette, jour, note=None, nom="alice"):
            return CookLog(owner_id=b.ids[nom], recipe_id=uuid.UUID(recette), cooked_on=jour, rating=note)

        await b.ajouter(
            log(curry, date(2025, 12, 31)), log(curry, date(2026, 1, 1), 4), log(curry, date(2026, 3, 2)),
            log(soupe, date(2026, 3, 2), 5), log(soupe, date(2026, 5, 9)),
        )
        r = await b.alice("GET", "/stats/year", params={"year": 2026})
        assert (r["dishes"], r["recipes"], r["discovered"], r["average_rating"], r["years"]) == (4, 2, 1, 4.5, [2026, 2025])
        assert r["days"][1] == {"date": "2026-03-02", "count": 2, "titles": ["Curry", "Soupe"]}
        assert [(t["title"], t["count"]) for t in r["top"]] == [("Soupe", 2), ("Curry", 2)]
        assert r["categories"] == [{"category": "plat", "count": 2}, {"category": "soupe", "count": 2}]
        assert [f["title"] for f in r["forgotten"]] == ["Tarte oubliée"] and r["forgotten_total"] == 1

        vide = await b.bob("GET", "/stats/year", params={"year": 2026})
        assert (vide["dishes"], vide["days"], vide["average_rating"], vide["years"]) == (0, [], None, [2026])
        assert [f["title"] for f in vide["forgotten"]] == ["Oubliée de Bob"]
        await b.alice("GET", "/stats/year", params={"year": 1}, statut=422)

    essai(["stats"], scenario)
