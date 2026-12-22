// Liste enregistrée → lignes du formulaire, avec un intertitre à chaque
// changement de section (un intertitre vide = retour « sans section »).
export function toRows(items = []) {
  const rows = []
  let current = null
  for (const { section, ...item } of items) {
    const next = section || null
    if (next !== current) rows.push({ isSection: true, title: next || '' })
    current = next
    rows.push(item)
  }
  return rows
}

// Lignes du formulaire → liste enregistrée : chaque élément prend la section
// du dernier intertitre au-dessus de lui.
export function fromRows(rows) {
  let section = null
  const items = []
  for (const row of rows) {
    if (row.isSection) section = row.title.trim() || null
    else items.push(section ? { ...row, section } : row)
  }
  return items
}
