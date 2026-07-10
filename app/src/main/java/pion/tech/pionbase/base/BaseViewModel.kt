package pion.tech.pionbase.base

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.parcelize.Parcelize
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import java.util.TreeMap

private const val UI_STATE_KEY = "mvi_ui_state"
private const val DEFAULT_INTENT_CONCURRENCY = 4

@Parcelize
data class EmptyUiState(
    val isIdle: Boolean = true,
) : Parcelable

sealed interface EmptyIntent {
    data object NoOp : EmptyIntent
}

sealed interface EmptyPartialState {
    data object NoChange : EmptyPartialState
}

abstract class BaseViewModel<State, Event>(
    initialState: State,
) : ViewModel() {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<State> = _uiState.asStateFlow()

    private val _uiEvent = Channel<Event>(Channel.BUFFERED)
    val uiEvent = _uiEvent.receiveAsFlow()

    protected fun setState(reduce: State.() -> State) {
        _uiState.update { it.reduce() }
    }

    protected suspend fun setEvent(event: Event) {
        _uiEvent.send(event)
    }
}

abstract class BaseMviViewModel<UiState : Parcelable, PartialState, Intent>(
    savedStateHandle: SavedStateHandle,
    initialState: UiState,
) : ViewModel() {
    private val intents = MutableSharedFlow<Intent>()
    private val uiStateMachine = savedStateHandle.asUiStateMachine(initialState)

    val uiState: StateFlow<UiState> = uiStateMachine.asStateFlow()

    init {
        viewModelScope.launch {
            intents
                .flatMapConcurrently(transform = ::mapIntents)
                .scan(initial = uiState.value, operation = ::reduceUiState)
                .collect(uiStateMachine)
        }
    }

    fun setIntent(intent: Intent) {
        viewModelScope.launch {
            intents.emit(intent)
        }
    }

    protected abstract fun mapIntents(intent: Intent): Flow<PartialState>

    protected abstract fun reduceUiState(
        previousState: UiState,
        partialState: PartialState,
    ): UiState
}

class UiStateMachine<State : Parcelable>(
    private val savedStateHandle: SavedStateHandle,
    initialState: State,
) : FlowCollector<State> {
    private val state = savedStateHandle.getStateFlow(UI_STATE_KEY, initialState)

    fun asStateFlow(): StateFlow<State> = state

    override suspend fun emit(value: State) {
        savedStateHandle[UI_STATE_KEY] = value
    }
}

fun <State : Parcelable> SavedStateHandle.asUiStateMachine(
    initialState: State,
): UiStateMachine<State> = UiStateMachine(this, initialState)

fun <T, R> Flow<T>.flatMapConcurrently(
    concurrency: Int = DEFAULT_INTENT_CONCURRENCY,
    transform: (T) -> Flow<R>,
): Flow<R> =
    channelFlow {
        val semaphore = Semaphore(concurrency)
        val events = Channel<IndexedEvent<R>>(Channel.UNLIMITED)
        val pending = TreeMap<Long, MutableList<R>>()
        val completed = mutableSetOf<Long>()
        var nextIndex = 0L
        var nextToEmit = 0L

        launch {
            collect { value ->
                val index = nextIndex++
                launch {
                    semaphore.withPermit {
                        transform(value).collect { partialState ->
                            events.send(IndexedEvent.Value(index, partialState))
                        }
                    }
                    events.send(IndexedEvent.Complete(index))
                }
            }
        }

        for (event in events) {
            when (event) {
                is IndexedEvent.Value -> {
                    if (event.index == nextToEmit) {
                        send(event.value)
                    } else {
                        pending.getOrPut(event.index) { mutableListOf() } += event.value
                    }
                }
                is IndexedEvent.Complete -> {
                    completed += event.index
                }
            }

            while (true) {
                val values = pending.remove(nextToEmit)
                values?.forEach { send(it) }
                if (!completed.remove(nextToEmit)) break
                nextToEmit++
            }
        }
    }

private sealed interface IndexedEvent<out T> {
    data class Value<T>(
        val index: Long,
        val value: T,
    ) : IndexedEvent<T>

    data class Complete(
        val index: Long,
    ) : IndexedEvent<Nothing>
}

/**
 * Launch a coroutine with exception handling
 * @param dispatcher The dispatcher to use
 * @param onError Callback for error handling
 * @param block The coroutine block to execute
 */
private fun ViewModel.launchWithExceptionHandler(
    dispatcher: CoroutineDispatcher,
    onError: (Throwable) -> Unit = { },
    block: suspend CoroutineScope.() -> Unit,
): Job {
    val exceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            Timber.e("${this::class.java.simpleName} error: $throwable")
            viewModelScope.launch(Dispatchers.Main) {
                onError(throwable)
            }
        }
    return viewModelScope.launch(dispatcher + exceptionHandler, block = block)
}

fun ViewModel.launchIO(
    onError: (Throwable) -> Unit = { },
    block: suspend CoroutineScope.() -> Unit,
): Job = launchWithExceptionHandler(Dispatchers.IO, onError, block)

fun ViewModel.launchDefault(
    onError: (Throwable) -> Unit = { },
    block: suspend CoroutineScope.() -> Unit,
): Job = launchWithExceptionHandler(Dispatchers.Default, onError, block)

fun ViewModel.launchMain(
    onError: (Throwable) -> Unit = { },
    block: suspend CoroutineScope.() -> Unit,
): Job = launchWithExceptionHandler(Dispatchers.Main, onError, block)
