"""Le frigo d'un compte, et le classement des recettes qui en tient compte."""

from banc import essai

from app.services import grocery


def test_what_must_be_used_soon_comes_first():
    recipes = [
        {"id": "omelette", "ingredients": [{"name": "œufs"}]},
        {"id": "gratin", "ingredients": [{"name": "courgettes"}, {"name": "crème"}]},
        {"id": "tajine", "ingredients": [{"name": "courgettes"}, *({"name": n} for n in ("agneau", "abricots", "miel"))]},
    ]
    ranked = grocery.rank_by_pantry(recipes, ["œufs", "courgette"], soon=["courgette"])
    assert [r["recipe"]["id"] for r in ranked] == ["gratin", "omelette", "tajine"]
    assert [r["use_soon"] for r in ranked] == [["courgette"], [], ["courgette"]]


def test_pantry_belongs_to_one_account():
    async def scenario(b):
        items = await b.alice("POST", "/pantry", json={"names": ["Tomates", " tomate ", "", "Feta"]})
        assert [i["name"] for i in items] == ["Feta", "Tomates"]
        tomates = items[1]["id"]
        assert await b.bob("GET", "/pantry") == []
        await b.bob("PATCH", f"/pantry/{tomates}", json={"use_soon": True}, statut=404)
        await b.bob("DELETE", f"/pantry/{tomates}", statut=404)
        await b.bob("DELETE", "/pantry")

        await b.alice("PATCH", f"/pantry/{tomates}", json={"use_soon": True})
        assert [(i["name"], i["use_soon"]) for i in await b.alice("GET", "/pantry")] == [("Tomates", True), ("Feta", False)]
        await b.alice("DELETE", f"/pantry/{tomates}")
        assert [i["name"] for i in await b.alice("GET", "/pantry")] == ["Feta"]
        await b.alice("DELETE", "/pantry")
        assert await b.alice("GET", "/pantry") == []

    essai(["pantry"], scenario)


def test_what_to_cook_reads_the_saved_pantry():
    async def scenario(b):
        await b.recette("Omelette", ["œufs"])
        await b.recette("Salade grecque", ["tomates", "feta", "concombre"])
        for item in await b.alice("POST", "/pantry", json={"names": ["œufs", "tomates", "feta"]}):
            if item["name"] == "tomates":
                await b.alice("PATCH", f"/pantry/{item['id']}", json={"use_soon": True})
        found = await b.alice("POST", "/recipes/what-to-cook", json={})
        assert [(m["recipe"]["title"], m["missing"], m["use_soon"]) for m in found] == [
            ("Salade grecque", ["concombre"], ["tomates"]), ("Omelette", [], []),
        ]
        # Une liste donnée (anciennes versions de l'appli) reste prioritaire.
        found = await b.alice("POST", "/recipes/what-to-cook", json={"ingredients": ["œufs"]})
        assert [m["recipe"]["title"] for m in found] == ["Omelette"]

    essai(["pantry", "recipes"], scenario)
