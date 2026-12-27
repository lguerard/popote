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


def test_owned_ingredients_are_matched_carefully():
    fridge = ["lait", "pommes", "tomates", "Beurre demi-sel", "kimchi"]
    owned = ["Lait entier", "tomate", "beurre", "kimchi"]
    to_buy = ["lait de coco", "pommes de terre", "concentré de tomate", "tomates cerises", "kimchi blanc", "farine", ""]
    assert [n for n in owned + to_buy if grocery.owns(n, fridge)] == owned
    assert [n for n in ("Lessive", "papier toilette", "Sacs poubelle", "Riz", "galettes de riz") if grocery.is_food(n)] == [
        "Riz", "galettes de riz"]


def test_broth_is_not_a_vegetable():
    assert grocery.guess_aisle("Bouillon de légumes") == grocery.guess_aisle("bouillon de bœuf") == "Épicerie salée"


def test_shopping_takes_the_pantry_into_account():
    async def scenario(b):
        rid = await b.recette("Gratin", [("500", "g", "courgettes"), ("20", "cl", "crème"), ("2", None, "œufs"), "sel"])
        await b.alice("POST", "/pantry", json={"names": ["œufs", "sel"]})

        def lignes(liste):
            return {i["name"]: (i["quantity"], i["unit"], i["checked"], i["in_pantry"]) for i in liste["items"]}

        # Page Frigo : seulement ce qui manque, avec les quantités.
        liste = await b.alice("POST", "/shopping/items/generate", json={"recipe_ids": [rid], "replace": False, "pantry": "skip"})
        assert lignes(liste) == {"Courgettes": ("500", "g", False, False), "Crème": ("20", "cl", False, False)}
        # Deux fois : les quantités s'additionnent.
        liste = await b.alice("POST", "/shopping/items/generate", json={"recipe_ids": [rid], "replace": False, "pantry": "skip"})
        assert lignes(liste)["Courgettes"][:2] == ("1", "kg")
        # Ajout d'une recette : ce qu'on a déjà arrive coché.
        liste = await b.alice("POST", "/shopping/items/generate", json={"recipe_ids": [rid], "pantry": "check"})
        assert lignes(liste) == {
            "Courgettes": ("500", "g", False, False), "Crème": ("20", "cl", False, False),
            "Œufs": ("2", None, True, True), "Sel": (None, None, True, True),
        }
        # Anciennes versions de l'appli : rien ne change.
        liste = await b.alice("POST", "/shopping/items/generate", json={"recipe_ids": [rid]})
        assert not any(i["checked"] for i in liste["items"])

    essai(["pantry", "shopping", "recipes"], scenario)


def test_checked_items_go_to_the_pantry():
    async def scenario(b):
        await b.alice("POST", "/pantry", json={"names": ["tomates"]})
        for name in ("Tomates", "Feta", "Lessive", "Pain"):
            item = await b.alice("POST", "/shopping/items", json={"name": name})
            if name != "Pain":
                await b.alice("PATCH", f"/shopping/items/{item['id']}", json={"checked": True})
        liste = await b.alice("POST", "/shopping/items/to-pantry")
        assert [i["name"] for i in liste["items"]] == ["Pain"]
        assert [i["name"] for i in await b.alice("GET", "/pantry")] == ["Feta", "tomates"]
        assert await b.bob("GET", "/pantry") == []

    essai(["pantry", "shopping"], scenario)
