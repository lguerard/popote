"""L'ordre des rayons, propre à chaque compte."""

from banc import essai

from app.services.grocery import AISLES


def test_aisle_order_follows_the_account():
    async def scenario(b):
        for name in ("Pain", "Lait", "Carottes"):
            await b.alice("POST", "/shopping/items", json={"name": name})

        def noms(liste):
            return [i["name"] for i in liste["items"]]

        liste = await b.alice("GET", "/shopping/items")
        assert noms(liste) == ["Carottes", "Lait", "Pain"] and liste["aisles"] == list(AISLES)

        # Un rayon inconnu est ignoré, ceux qui manquent suivent.
        liste = await b.alice("PUT", "/shopping/aisles", json={"aisles": ["Boulangerie", "Jardinerie", "Crèmerie et œufs"]})
        assert noms(liste) == ["Pain", "Lait", "Carottes"]
        assert liste["aisles"][:3] == ["Boulangerie", "Crèmerie et œufs", "Fruits et légumes"]
        assert sorted(liste["aisles"]) == sorted(AISLES)
        assert (await b.bob("GET", "/shopping/items"))["aisles"] == list(AISLES)

        # Le lien du foyer suit le même ordre.
        jeton = (await b.alice("POST", "/shopping/share"))["share_token"]
        publique = await b.bob("GET", f"/public/shopping/{jeton}")
        assert noms(publique) == ["Pain", "Lait", "Carottes"] and publique["aisles"] == liste["aisles"]

        assert (await b.alice("PUT", "/shopping/aisles", json={"aisles": []}))["aisles"] == list(AISLES)

    essai(["shopping", "public"], scenario)
