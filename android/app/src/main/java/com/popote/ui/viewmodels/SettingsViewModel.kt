package com.popote.ui.viewmodels

import com.popote.data.tr
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.popote.data.RecipeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = RecipeRepository(app)

    val serverUrl = repo.serverUrl
    val userName = repo.userName

    fun logout() {
        viewModelScope.launch { repo.logout() }
    }

    private val _langueError = MutableStateFlow<String?>(null)
    val langueError: StateFlow<String?> = _langueError.asStateFlow()
    private val _langueSaving = MutableStateFlow(false)
    val langueSaving: StateFlow<Boolean> = _langueSaving.asStateFlow()

    fun changerLangue(code: String) {
        viewModelScope.launch {
            _langueSaving.value = true
            _langueError.value = null
            try {
                repo.changerLangue(code)
            } catch (e: Exception) {
                _langueError.value = tr("Langue non enregistrée : {0}", repo.describe(e))
            } finally {
                _langueSaving.value = false
            }
        }
    }

    private val _testResult = MutableStateFlow<String?>(null)
    val testResult: StateFlow<String?> = _testResult.asStateFlow()

    fun saveUrl(url: String) {
        viewModelScope.launch { repo.saveServerUrl(url) }
    }

    fun testConnection(url: String) {
        viewModelScope.launch {
            repo.saveServerUrl(url)
            val ok = repo.checkHealth()
            _testResult.value = if (ok) tr("✓ Connecté !") else tr("✗ Serveur inaccessible")
        }
    }

    fun clearTestResult() { _testResult.value = null }
}
