package com.hhst.youtubelite.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.WeakHashMap

/**
 * One collector per app-wide [StateFlow], however many composables read it. collectAsState
 * starts a coroutine for each caller, and a feed card reads several settings flows, so a
 * scroll started (and cancelled) a handful of coroutines per card. Only for flows that live
 * as long as the app (the service singletons): the collector is never cancelled.
 */
internal object SharedFlowStates {
    private val states = WeakHashMap<StateFlow<*>, State<*>>()
    // Unconfined: the state follows the flow on whichever thread sets it, with no dispatch.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Suppress("UNCHECKED_CAST")
    fun <T> of(flow: StateFlow<T>): State<T> = synchronized(states) {
        states.getOrPut(flow) {
            mutableStateOf(flow.value).also { state -> scope.launch { flow.collect { state.value = it } } }
        } as State<T>
    }
}

/** [collectAsState][androidx.compose.runtime.collectAsState] for an app-lifetime flow; see [SharedFlowStates]. */
@Composable
internal fun <T> StateFlow<T>.sharedState(): State<T> = remember(this) { SharedFlowStates.of(this) }
