import axios from 'axios'

export const api = axios.create({ baseURL: '/api' })

// Le jeton est posé une fois pour toutes sur l'instance : chaque appel
// existant le porte sans avoir à être modifié.
export function setAuthToken(token) {
  if (token) api.defaults.headers.common.Authorization = `Bearer ${token}`
  else delete api.defaults.headers.common.Authorization
}

export const register = (data) => api.post('/auth/register', data).then(r => r.data)
export const login = (data) => api.post('/auth/login', data).then(r => r.data)
export const listUsers = (includeArchived = false) =>
  api.get('/auth/users', { params: { include_archived: includeArchived } }).then(r => r.data)
export const approveUser = (id) => api.post(`/auth/users/${id}/approve`).then(r => r.data)
export const rejectUser = (id) => api.post(`/auth/users/${id}/reject`).then(r => r.data)
export const updateLanguage = (language) => api.patch('/auth/me', { language }).then(r => r.data)
// Passkeys : chaque "start" renvoie { options, challenge_id }, le
// challenge_id revient avec le "finish" correspondant.
export const startPasskeyRegistration = () => api.post('/auth/passkeys/start-registration').then(r => r.data)
export const finishPasskeyRegistration = (data) => api.post('/auth/passkeys/finish-registration', data).then(r => r.data)
export const listPasskeys = () => api.get('/auth/passkeys').then(r => r.data)
export const deletePasskey = (id) => api.delete(`/auth/passkeys/${id}`)
export const startPasskeyLogin = (email) => api.post('/auth/passkeys/start-authentication', { email: email || null }).then(r => r.data)
export const finishPasskeyLogin = (data) => api.post('/auth/passkeys/finish-authentication', data).then(r => r.data)

export const getRecipes = (params) => api.get('/recipes', { params }).then(r => r.data)
export const getTags = () => api.get('/recipes/tags').then(r => r.data)
export const getRecipe = (id) => api.get(`/recipes/${id}`).then(r => r.data)
export const createRecipe = (data) => api.post('/recipes', data).then(r => r.data)
export const updateRecipe = (id, data) => api.put(`/recipes/${id}`, data).then(r => r.data)
export const deleteRecipe = (id) => api.delete(`/recipes/${id}`)
export const toggleFavorite = (id) => api.post(`/recipes/${id}/favorite`).then(r => r.data)
export const analyzeNutrition = (id) => api.post(`/recipes/${id}/nutrition`).then(r => r.data)
export const uploadThumbnail = (id, file) => {
  const form = new FormData()
  form.append('file', file)
  return api.post(`/recipes/${id}/thumbnail`, form, { headers: { 'Content-Type': 'multipart/form-data' } }).then(r => r.data)
}
export const generateThumbnail = (id) => api.post(`/recipes/${id}/thumbnail/generate`).then(r => r.data)
export const restoreThumbnail = (id) => api.post(`/recipes/${id}/thumbnail/restore`).then(r => r.data)
export const deleteThumbnail = (id) => api.delete(`/recipes/${id}/thumbnail`).then(r => r.data)
export const getBulkThumbnailStatus = () => api.get('/recipes/thumbnails/status').then(r => r.data)
export const getImageModel = () => api.get('/image-model').then(r => r.data)
export const setImageModel = (model) => api.put('/image-model', { model }).then(r => r.data)
export const regenerateAllThumbnails = () => api.post('/recipes/thumbnails/regenerate-all').then(r => r.data)
export const submitExtraction = (input, generateImage = false) =>
  api.post('/extract', { input, generate_image: generateImage }).then(r => r.data)
/** Les photos d'UNE recette, dans l'ordre des pages. */
export const submitImageExtraction = (files) => {
  const form = new FormData()
  for (const f of files) form.append('file', f)
  return api.post('/extract/image', form, { headers: { 'Content-Type': 'multipart/form-data' } }).then(r => r.data)
}
export const getTaskStatus = (id) => api.get(`/tasks/${id}`).then(r => r.data)
// Import de plusieurs liens : extraits l'un après l'autre côté serveur.
export const submitBatchExtraction = (text) => api.post('/extract/batch', { text }).then(r => r.data)
// Sauvegarde complète (recettes, images, carnets, historique) en .zip
export const downloadBackup = () => api.get('/backup', { responseType: 'blob' })
export const importBackup = (file, onProgress) => {
  const form = new FormData()
  for (const f of files) form.append('file', f)
  return api.post('/backup/import', form, {
    onUploadProgress: (e) => e.total && onProgress?.(e.loaded / e.total),
    timeout: 0,
  }).then(r => r.data)
}
export const getTasksStatus = (ids) => api.get('/tasks', { params: { ids: ids.join(',') } }).then(r => r.data)
export const getShoppingList = (recipe_ids) => api.post('/shopping-list', { recipe_ids }).then(r => r.data)
export const getMealPlans = (params) => api.get('/meal-plans', { params }).then(r => r.data)
export const getMealNutrition = (params) => api.get('/meal-plans/nutrition', { params }).then(r => r.data)
export const suggestMeals = (data) => api.post('/meal-plans/suggest', data).then(r => r.data)
export const createMealPlan = (data) => api.post('/meal-plans', data).then(r => r.data)
export const deleteMealPlan = (id) => api.delete(`/meal-plans/${id}`)
export const getYear = (year) => api.get('/stats/year', { params: { year } }).then(r => r.data)
export const getAchievements = () => api.get('/achievements').then(r => r.data)
export const trackCookingMode = () => api.post('/achievements/cooking-mode').catch(() => {})

// Historique et avis
export const patchRecipe = (id, data) => api.patch(`/recipes/${id}`, data).then(r => r.data)
export const markCooked = (id, data = {}) => api.post(`/recipes/${id}/cooked`, data).then(r => r.data)
export const getCookHistory = (id) => api.get(`/recipes/${id}/history`).then(r => r.data)
export const deleteCookLog = (id, logId) => api.delete(`/recipes/${id}/history/${logId}`).then(r => r.data)

// Réextraction, partage
export const reextractRecipe = (id, replaceImage = false) =>
  api.post(`/recipes/${id}/reextract`, null, { params: { replace_image: replaceImage } }).then(r => r.data)
export const shareRecipe = (id) => api.post(`/recipes/${id}/share`).then(r => r.data)
export const unshareRecipe = (id) => api.delete(`/recipes/${id}/share`).then(r => r.data)

// « Qu'est-ce que je cuisine ? »
export const getPantry = () => api.get('/pantry').then(r => r.data)
export const addPantry = (names) => api.post('/pantry', { names }).then(r => r.data)
export const updatePantry = (id, data) => api.patch(`/pantry/${id}`, data).then(r => r.data)
export const deletePantry = (id) => api.delete(`/pantry/${id}`)
export const clearPantry = () => api.delete('/pantry')
export const whatToCook = (data) => api.post('/recipes/what-to-cook', data).then(r => r.data)

// Carnets
export const getCollections = (recipeId) =>
  api.get('/collections', { params: recipeId ? { recipe_id: recipeId } : {} }).then(r => r.data)
export const getCollection = (id) => api.get(`/collections/${id}`).then(r => r.data)
export const createCollection = (data) => api.post('/collections', data).then(r => r.data)
export const updateCollection = (id, data) => api.patch(`/collections/${id}`, data).then(r => r.data)
export const deleteCollection = (id) => api.delete(`/collections/${id}`)
export const addToCollection = (id, recipeId) => api.put(`/collections/${id}/recipes/${recipeId}`)
export const removeFromCollection = (id, recipeId) => api.delete(`/collections/${id}/recipes/${recipeId}`)
export const shareCollection = (id) => api.post(`/collections/${id}/share`).then(r => r.data)
export const unshareCollection = (id) => api.delete(`/collections/${id}/share`).then(r => r.data)

// Applis connectées : jeton de lecture pour NutriTrace (API au format Mealie)
export const getIntegrations = () => api.get('/integrations').then(r => r.data)
export const createIntegrationToken = () => api.post('/integrations/token').then(r => r.data)
export const revokeIntegrationToken = () => api.delete('/integrations/token')

// Liste de courses persistée
export const getShoppingItems = () => api.get('/shopping/items').then(r => r.data)
export const generateShoppingItems = (data) => api.post('/shopping/items/generate', data).then(r => r.data)
export const addShoppingItem = (data) => api.post('/shopping/items', data).then(r => r.data)
export const updateShoppingItem = (id, data) => api.patch(`/shopping/items/${id}`, data).then(r => r.data)
export const deleteShoppingItem = (id) => api.delete(`/shopping/items/${id}`)
export const clearShoppingItems = (onlyChecked) =>
  api.delete('/shopping/items', { params: { only_checked: onlyChecked } })
export const checkedToPantry = () => api.post('/shopping/items/to-pantry').then(r => r.data)
export const orderAisles = (aisles) => api.put('/shopping/aisles', { aisles }).then(r => r.data)
export const shareShoppingList = () => api.post('/shopping/share').then(r => r.data)
export const unshareShoppingList = () => api.delete('/shopping/share').then(r => r.data)

// Pages publiques : instance sans jeton, pour ne jamais envoyer celui de
// la personne connectée sur un lien qu'on lui a partagé.
const publicApi = axios.create({ baseURL: '/api/public' })
export const getPublicRecipe = (token) => publicApi.get(`/recipes/${token}`).then(r => r.data)
export const getPublicCollection = (token) => publicApi.get(`/collections/${token}`).then(r => r.data)
export const getPublicCollectionRecipe = (token, id) =>
  publicApi.get(`/collections/${token}/recipes/${id}`).then(r => r.data)
export const getPublicShopping = (token) => publicApi.get(`/shopping/${token}`).then(r => r.data)
export const checkPublicShoppingItem = (token, id, checked) =>
  publicApi.patch(`/shopping/${token}/items/${id}`, { checked }).then(r => r.data)

export const publicLink = (path) => `${window.location.origin}${path}`

// Partage avec d'autres comptes (copies, avec un badge « de … »)
export const getShareableUsers = () => api.get('/sharing/users').then(r => r.data)
export const sendRecipes = (data) => api.post('/sharing/send', data).then(r => r.data)
export const getAutomaticShares = () => api.get('/sharing/automatic').then(r => r.data)
export const stopSending = (userId) => api.delete(`/sharing/automatic/${userId}`)
export const stopReceiving = (userId) => api.delete(`/sharing/automatic/from/${userId}`)

// Page HTML avec données schema.org/Recipe, pour l'import de MyFitnessPal
// ?scale=…&portions=… : version multipliée affichée dans l'appli.
export const importPageLink = (token, { scale = 1, portions = null } = {}) => {
  const params = new URLSearchParams()
  if (scale !== 1) params.set('scale', String(Math.round(scale * 10000) / 10000))
  if (portions) params.set('portions', String(portions))
  const query = params.toString()
  return publicLink(`/api/public/recipes/${token}/page${query ? `?${query}` : ''}`)
}
