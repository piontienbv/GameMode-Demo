# MVI Architecture trong Pion-Base

Tài liệu này giải thích mô hình MVI hiện tại của project, cách sử dụng khi tạo hoặc sửa ViewModel, và điểm khác biệt so với MVVM cũ.

## Tổng Quan

Project hiện hỗ trợ hai kiểu base ViewModel:

- `BaseViewModel<State, Event>`: MVVM truyền thống, phù hợp màn đơn giản.
- `BaseMviViewModel<UiState, PartialState, Intent>`: MVI có intent queue, reducer, và `SavedStateHandle`.

MVI dùng pipeline cố định trong `BaseMviViewModel`:

```text
UI action
    -> Intent
    -> mapIntents(intent): Flow<PartialState>
    -> flatMapConcurrently(...)
    -> reduceUiState(previousState, partialState)
    -> UiStateMachine
    -> StateFlow<UiState>
    -> Fragment render
```

Các file chính:

- `app/src/main/java/pion/tech/pionbase/base/BaseViewModel.kt`
- `app/src/main/java/pion/tech/pionbase/di/InitialStateModule.kt`
- `app/src/main/java/pion/tech/pionbase/feature/home/HomeViewModel.kt`
- `app/src/main/java/pion/tech/pionbase/feature/language/LanguageViewModel.kt`
- `app/src/main/java/pion/tech/pionbase/app/CommonViewModel.kt`

## Chọn Base ViewModel

### BaseViewModel cho MVVM truyền thống

Dùng khi màn hình đơn giản, ít action async cạnh tranh nhau, hoặc không cần reducer/intent queue.

```kotlin
class SimpleViewModel(
    repository: Repository,
) : BaseViewModel<SimpleUiState, Nothing>(SimpleUiState()) {
    fun loadData() {
        setState { copy(isLoading = true) }
        // call repository, then setState { ... }
    }
}
```

API chính:

- `uiState: StateFlow<State>`
- `uiEvent`
- `setState { copy(...) }`
- `setEvent(event)`

### BaseMviViewModel cho MVI

Dùng khi màn có nhiều intent async, cần partial state được apply theo đúng thứ tự submit, hoặc muốn reducer thuần để dễ test.

## Thành Phần Chính

### UiState

`UiState` là data class chứa toàn bộ dữ liệu mà màn hình cần render.

Ví dụ trong `HomeViewModel`:

```kotlin
@Parcelize
data class HomeUiState(
    val isLoading: Boolean = false,
    val installedApps: List<InstalledAppUIModel> = emptyList(),
    val error: String? = null,
) : Parcelable
```

Quy ước:

- State phải là `Parcelable`.
- Không lưu `Throwable` trong state; dùng `String?`, error type, hoặc UI text model.
- Không ghi state trực tiếp từ ViewModel con.
- State chỉ thay đổi trong `reduceUiState`.

### Intent

`Intent` mô tả hành động hoặc yêu cầu từ UI/business flow.

```kotlin
sealed interface HomeIntent {
    data object LoadInstalledApps : HomeIntent
}
```

UI hoặc public method trong ViewModel gửi intent bằng:

```kotlin
fun getInstalledApps() {
    setIntent(HomeIntent.LoadInstalledApps)
}
```

### PartialState

`PartialState` là kết quả trung gian của một intent. Nó không phải toàn bộ state màn hình, chỉ là một thay đổi nhỏ sẽ được reducer fold vào state hiện tại.

```kotlin
sealed interface HomePartialState {
    data object Loading : HomePartialState
    data class Loaded(val installedApps: List<InstalledAppUIModel>) : HomePartialState
    data class Failed(val message: String) : HomePartialState
}
```

### mapIntents

`mapIntents` chuyển intent thành `Flow<PartialState>`.

```kotlin
override fun mapIntents(intent: HomeIntent): Flow<HomePartialState> =
    when (intent) {
        HomeIntent.LoadInstalledApps -> loadInstalledApps()
    }
```

Trong các hàm xử lý async, emit partial state theo từng bước:

```kotlin
private fun loadInstalledApps(): Flow<HomePartialState> =
    flow {
        emit(HomePartialState.Loading)
        installedAppsRepository.getInstalledApps().collect { result ->
            when (result) {
                is Result.Success ->
                    emit(HomePartialState.Loaded(result.data.map { it.toPresentation() }))
                is Result.Error ->
                    emit(HomePartialState.Failed(result.error.message.orEmpty()))
            }
        }
    }
```

### reduceUiState

Reducer là nơi duy nhất tạo state mới.

```kotlin
override fun reduceUiState(
    previousState: HomeUiState,
    partialState: HomePartialState,
): HomeUiState =
    when (partialState) {
        HomePartialState.Loading -> previousState.copy(isLoading = true, error = null)
        is HomePartialState.Loaded ->
            previousState.copy(
                isLoading = false,
                installedApps = partialState.installedApps,
                error = null,
            )
        is HomePartialState.Failed ->
            previousState.copy(
                isLoading = false,
                error = partialState.message,
            )
    }
```

Quy tắc quan trọng:

- Reducer phải pure.
- Không gọi repository trong reducer.
- Không launch coroutine trong reducer.
- Không log, navigate, show toast, hoặc tạo side effect trong reducer.

## BaseMviViewModel Hoạt Động Như Thế Nào

`BaseMviViewModel` giữ queue intent bằng `MutableSharedFlow`.

```kotlin
private val intents = MutableSharedFlow<Intent>()
```

Khi gọi `setIntent`, intent được đưa vào queue:

```kotlin
fun setIntent(intent: Intent) {
    viewModelScope.launch {
        intents.emit(intent)
    }
}
```

Pipeline xử lý:

```kotlin
intents
    .flatMapConcurrently(transform = ::mapIntents)
    .scan(initial = uiState.value, operation = ::reduceUiState)
    .collect(uiStateMachine)
```

`flatMapConcurrently` trong project xử lý các intent song song nhưng chỉ emit partial state theo thứ tự intent được submit. Nhờ vậy:

- Công việc async không block UI.
- Nhiều intent có thể chạy song song.
- State cuối vẫn đi theo thứ tự hành động người dùng.
- Reducer có một nguồn ghi state duy nhất.

## UiStateMachine và Process Death

State không được giữ bằng `MutableStateFlow` trực tiếp trong ViewModel con. `BaseMviViewModel` dùng `UiStateMachine`:

```kotlin
private val uiStateMachine = savedStateHandle.asUiStateMachine(initialState)
val uiState: StateFlow<State> = uiStateMachine.asStateFlow()
```

Khi reducer tạo state mới, `UiStateMachine` ghi vào `SavedStateHandle`:

```kotlin
override suspend fun emit(value: State) {
    savedStateHandle[UI_STATE_KEY] = value
}
```

Vì vậy state có khả năng phục hồi sau process death, miễn là state và các field bên trong là `Parcelable`.

## Initial State

Initial state được inject qua Hilt trong `InitialStateModule`:

```kotlin
@Module
@InstallIn(ViewModelComponent::class)
object InitialStateModule {
    @Provides
    fun provideHomeUiState(): HomeUiState = HomeUiState()
}
```

ViewModel nhận state qua constructor:

```kotlin
@HiltViewModel
class HomeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    initialState: HomeUiState,
    private val installedAppsRepository: InstalledAppsRepository,
) : BaseMviViewModel<HomeUiState, HomePartialState, HomeIntent>(
    savedStateHandle = savedStateHandle,
    initialState = initialState,
)
```

Cách này giúp test dễ hơn vì initial state không bị hardcode trong base hoặc trong ViewModel.

## Cách Tạo ViewModel MVI Mới

1. Tạo `UiState`.

```kotlin
@Parcelize
data class ProfileUiState(
    val isLoading: Boolean = false,
    val name: String = "",
    val error: String? = null,
) : Parcelable
```

2. Tạo `Intent`.

```kotlin
sealed interface ProfileIntent {
    data object LoadProfile : ProfileIntent
    data class ChangeName(val name: String) : ProfileIntent
}
```

3. Tạo `PartialState`.

```kotlin
sealed interface ProfilePartialState {
    data object Loading : ProfilePartialState
    data class Loaded(val name: String) : ProfilePartialState
    data class NameChanged(val name: String) : ProfilePartialState
    data class Failed(val message: String) : ProfilePartialState
}
```

4. Implement ViewModel.

```kotlin
@HiltViewModel
class ProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    initialState: ProfileUiState,
    private val repository: ProfileRepository,
) : BaseMviViewModel<ProfileUiState, ProfilePartialState, ProfileIntent>(
    savedStateHandle = savedStateHandle,
    initialState = initialState,
) {
    fun loadProfile() {
        setIntent(ProfileIntent.LoadProfile)
    }

    fun changeName(name: String) {
        setIntent(ProfileIntent.ChangeName(name))
    }

    override fun mapIntents(intent: ProfileIntent): Flow<ProfilePartialState> =
        when (intent) {
            ProfileIntent.LoadProfile -> loadProfileFlow()
            is ProfileIntent.ChangeName -> flow {
                emit(ProfilePartialState.NameChanged(intent.name))
            }
        }

    override fun reduceUiState(
        previousState: ProfileUiState,
        partialState: ProfilePartialState,
    ): ProfileUiState =
        when (partialState) {
            ProfilePartialState.Loading -> previousState.copy(isLoading = true, error = null)
            is ProfilePartialState.Loaded ->
                previousState.copy(isLoading = false, name = partialState.name)
            is ProfilePartialState.NameChanged ->
                previousState.copy(name = partialState.name)
            is ProfilePartialState.Failed ->
                previousState.copy(isLoading = false, error = partialState.message)
        }

    private fun loadProfileFlow(): Flow<ProfilePartialState> = flow {
        emit(ProfilePartialState.Loading)
        // call repository, then emit Loaded or Failed
    }
}
```

5. Đăng ký initial state trong `InitialStateModule`.

```kotlin
@Provides
fun provideProfileUiState(): ProfileUiState = ProfileUiState()
```

6. Fragment chỉ collect `uiState` và gọi public methods hoặc `setIntent`.

```kotlin
viewModel.uiState.collectFlowOnView(viewLifecycleOwner) { state ->
    // render state
}

binding.btnReload.setPreventDoubleClick {
    viewModel.loadProfile()
}
```

## One-Time Event

`BaseMviViewModel` hiện chỉ quản lý pipeline state: `Intent -> PartialState -> UiState`.

Nếu một màn cần one-time event, khai báo `Channel` riêng ngay trong ViewModel đó thay vì đưa vào base.

Dùng event riêng cho những thứ không phải state bền vững:

- Navigate
- Snackbar/toast chỉ hiển thị một lần
- Mở dialog một lần

Không dùng event cho dữ liệu cần render lại sau rotation/process death.

Ví dụ:

```kotlin
private val _events = Channel<ProfileEvent>(Channel.BUFFERED)
val events = _events.receiveAsFlow()
```

## So Sánh Với MVVM Cũ

| Nội dung | MVVM cũ | MVI hiện tại |
|---|---|---|
| Gửi hành động | Gọi method trực tiếp như `getInstalledApps()` và method tự update state | Method chỉ submit `Intent` |
| Ghi state | Nhiều vị trí gọi `setState { ... }` | Chỉ `reduceUiState` tạo state mới |
| Async result | Callback `onSuccess/onError` update state trực tiếp | Repository result được map thành `PartialState` |
| Thứ tự hành động | Dễ bị race khi nhiều coroutine update cùng state | Intent xử lý concurrent nhưng partial được apply theo thứ tự submit |
| Test reducer | Khó tách vì logic nằm trong coroutine/callback | Reducer là function thuần, dễ test input/output |
| Process death | `MutableStateFlow` trong ViewModel mất khi process bị kill | `UiStateMachine` ghi state vào `SavedStateHandle` |
| Side effect | Dễ trộn vào state update | Tách qua event hoặc xử lý ngoài reducer |

## Ví Dụ Migration Từ MVVM Cũ

MVVM cũ:

```kotlin
fun getInstalledApps() {
    setState { copy(isLoading = true, error = null) }

    handleApiCall(
        apiCall = { installedAppsRepository.getInstalledApps() },
        onSuccess = { dtoList ->
            setState {
                copy(
                    isLoading = false,
                    installedApps = dtoList.map { it.toPresentation() },
                    error = null,
                )
            }
        },
        onError = { throwable ->
            setState { copy(isLoading = false, error = throwable) }
        },
    )
}
```

MVI hiện tại:

```kotlin
fun getInstalledApps() {
    setIntent(HomeIntent.LoadInstalledApps)
}

override fun mapIntents(intent: HomeIntent): Flow<HomePartialState> =
    when (intent) {
        HomeIntent.LoadInstalledApps -> loadInstalledApps()
    }

private fun loadInstalledApps(): Flow<HomePartialState> =
    flow {
        emit(HomePartialState.Loading)
        installedAppsRepository.getInstalledApps().collect { result ->
            when (result) {
                is Result.Success ->
                    emit(HomePartialState.Loaded(result.data.map { it.toPresentation() }))
                is Result.Error ->
                    emit(HomePartialState.Failed(result.error.message.orEmpty()))
            }
        }
    }
```

Điểm khác biệt quan trọng: phần gọi repository chỉ tạo `PartialState`; nó không tự ghi `UiState`.

## Checklist Khi Review ViewModel MVI

- State là `@Parcelize` và implements `Parcelable`.
- Initial state được inject qua `InitialStateModule`.
- UI action đi qua `Intent`.
- `mapIntents` chỉ map intent sang `Flow<PartialState>`.
- `reduceUiState` là pure function.
- Không gọi repository trong reducer.
- Không update state trực tiếp từ coroutine callback.
- Không lưu `Throwable`, `Context`, `View`, `Drawable` trực tiếp vào state trừ khi dùng `@IgnoredOnParcel` và chấp nhận mất field sau restore.
- Nếu cần event trong MVI, khai báo riêng trong ViewModel cụ thể; không đưa vào `BaseMviViewModel`.
