package com.lucafilippi.panelpath

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class UpdateViewModel : ViewModel() {
    private val repository = GitHubUpdateRepository()
    private val mutableState = MutableStateFlow(UpdateState())
    val state = mutableState.asStateFlow()

    fun check() {
        val previous = mutableState.value
        if (previous.status == UpdateStatus.CHECKING || System.currentTimeMillis() < previous.retryAt) return
        mutableState.value = previous.copy(status = UpdateStatus.CHECKING)
        viewModelScope.launch {
            mutableState.value = try {
                val release = repository.latest()
                UpdateState(updateStatus(BuildConfig.VERSION_NAME, release), release, repository.lastSuccessfulCheck)
            } catch (failure: UpdateFailure) {
                UpdateState(failure.status, previous.release, System.currentTimeMillis(),
                    failure.retryAt.coerceAtLeast(System.currentTimeMillis() + 5_000))
            }
        }
    }
}
