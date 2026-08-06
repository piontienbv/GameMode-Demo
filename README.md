# Pion-Base

## Game VPN Booster MVP

Game VPN is a View-system feature under `feature/gamevpn`; the existing DND/call/RAM Game Booster remains separate. Use `mockDebug` for the fully offline deterministic demo and `realDebug`/`realRelease` for the Retrofit + official WireGuard tunnel implementation.

```powershell
.\gradlew.bat :app:assembleMockDebug :app:testMockDebugUnitTest
.\gradlew.bat :app:assembleRealDebug :app:testRealDebugUnitTest
.\gradlew.bat :app:assembleRealRelease
```

Real Mode reads `GAME_VPN_BASE_URL` and `GAME_VPN_API_TOKEN` from the ignored `local.properties` file or environment. The Oracle Cloud lab backend, direct `gamevpn0` peer management, Caddy/sslip.io deployment, and secret-safe setup are in [server/gamevpn-backend](server/gamevpn-backend/README.md). Compile success does not establish an end-to-end handshake, NAT, exit IP, or per-app routing. See [architecture](docs/architecture.md), [measurement](docs/network-measurement.md), [server demo](docs/wireguard-server-demo.md), and the [OpenAPI contract](docs/backend-openapi.yaml).

Android template project sử dụng single-Activity với Jetpack Navigation Component, Hilt, Retrofit/Moshi, Room, DataStore, Glide và presentation layer linh hoạt giữa MVVM truyền thống và MVI.

![Kiến trúc ứng dụng](https://developer.android.com/static/topic/libraries/architecture/images/mad-arch-overview.png)

## Tech Stack

| Thành phần | Công nghệ |
|-----------|-----------|
| Language | Kotlin, JVM 17 |
| DI | Dagger Hilt |
| Navigation | Jetpack Navigation Component |
| Network | Retrofit2 + OkHttp3 + Moshi |
| Database | Room |
| Preferences | DataStore |
| Image | Glide + `PionGlideModule` |
| Async | Coroutines + Flow + StateFlow |
| Analytics | Firebase Analytics, Crashlytics, Remote Config |
| Logging | Timber, Chucker |
| SDK | Min 24, Target/Compile 35 |

## Modules

| Module | Mô tả |
|--------|------|
| `:app` | Ứng dụng chính (`pion.tech.pionbase`) |

Quảng cáo đang dùng dependency ngoài thay vì module `:LibAds` local.

## Cấu Trúc Feature

Mỗi feature nên giữ cấu trúc nhất quán:

```text
feature/{name}/
├── {Name}Fragment.kt       # UI + observer
├── {Name}FragmentEx.kt     # Extension functions: click, init, render
├── {Name}ViewModel.kt      # State + intent/action processing
├── adapter/                # RecyclerView adapters
├── dialog/                 # Dialogs
└── bottomSheet/            # Bottom sheets
```

## Base Classes

> Ưu tiên dùng base classes của project thay vì dùng trực tiếp class gốc Android.

| Thay vì | Dùng | Ghi chú |
|---------|------|---------|
| `Fragment` | `BaseFragment<VB, VM>` | ViewBinding + Hilt-ready ViewModel lookup |
| `ViewModel` | `BaseViewModel<State, Event>` | MVVM truyền thống, state đơn giản, có one-shot event |
| `ViewModel` | `BaseMviViewModel<UiState, PartialState, Intent>` | MVI, xử lý intent song song và reduce state theo thứ tự submit |
| `ListAdapter` | `BaseListAdapter<Item, ViewDataBinding>` | Adapter dùng binding layout item hiện có |
| `DialogFragment` | `BaseDialogFragment<VB>` | ViewBinding |
| `BottomSheetDialogFragment` | `BaseBottomSheetDialogFragment<VB>` | ViewBinding |

Kotlin base layer đã chuyển sang ViewBinding. `dataBinding = true` có thể vẫn còn trong Gradle để giữ tương thích với các layout XML cũ đang dùng `<layout>`.

### BaseFragment

Override 2 method chính:

- `init(view)` để setup view, adapter, listener.
- `subscribeObserver(view)` để observe `StateFlow`/`Flow`.

Base cung cấp sẵn `binding`, `viewModel`, `commonViewModel`, `navigator`, `dataStoreRepository`, `logger`, `showHideLoading()` và `onSystemBack { }`.

## Presentation Architecture

Project hiện có 2 base ViewModel để dùng linh hoạt theo độ phức tạp của màn hình.

### Khi dùng BaseViewModel

Dùng `BaseViewModel<State, Event>` cho màn hình đơn giản, ít hành động bất đồng bộ, state không cần phục hồi nguyên trạng sau process death, hoặc logic gần với MVVM truyền thống.

```kotlin
data class SettingUiState(
    val isLoading: Boolean = false,
)

sealed interface SettingEvent {
    data object NavigateBack : SettingEvent
}

@HiltViewModel
class SettingViewModel @Inject constructor(
) : BaseViewModel<SettingUiState, SettingEvent>(SettingUiState()) {

    fun onBackClick() {
        setEvent(SettingEvent.NavigateBack)
    }

    fun setLoading(isLoading: Boolean) {
        setState { copy(isLoading = isLoading) }
    }
}
```

### Khi dùng BaseMviViewModel

Dùng `BaseMviViewModel<UiState, PartialState, Intent>` cho màn hình có nhiều intent, nhiều tác vụ bất đồng bộ có thể chạy đồng thời, cần đảm bảo partial state được reduce theo thứ tự người dùng submit action, hoặc cần lưu state qua `SavedStateHandle`.

```kotlin
@Parcelize
data class ProfileUiState(
    val isLoading: Boolean = false,
    val name: String = "",
    val error: String? = null,
) : Parcelable

sealed interface ProfileIntent {
    data object LoadProfile : ProfileIntent
}

sealed interface ProfilePartialState {
    data object Loading : ProfilePartialState
    data class Loaded(val name: String) : ProfilePartialState
    data class Failed(val message: String) : ProfilePartialState
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ProfileInitialState initialState: ProfileUiState,
    private val repository: ProfileRepository,
) : BaseMviViewModel<ProfileUiState, ProfilePartialState, ProfileIntent>(
    savedStateHandle = savedStateHandle,
    initialState = initialState,
) {

    override fun mapIntents(intent: ProfileIntent): Flow<ProfilePartialState> = when (intent) {
        ProfileIntent.LoadProfile -> loadProfileFlow()
    }

    override fun reduceUiState(
        previousState: ProfileUiState,
        partialState: ProfilePartialState,
    ): ProfileUiState = when (partialState) {
        ProfilePartialState.Loading -> previousState.copy(isLoading = true, error = null)
        is ProfilePartialState.Loaded -> previousState.copy(isLoading = false, name = partialState.name)
        is ProfilePartialState.Failed -> previousState.copy(isLoading = false, error = partialState.message)
    }

    private fun loadProfileFlow(): Flow<ProfilePartialState> = flow {
        emit(ProfilePartialState.Loading)
        repository.loadProfile()
            .onSuccess { emit(ProfilePartialState.Loaded(it.name)) }
            .onFailure { emit(ProfilePartialState.Failed(it.message.orEmpty())) }
    }
}
```

Quy tắc chính của MVI trong project:

- `mapIntents()` luôn trả về `Flow<PartialState>`.
- `reduceUiState()` phải pure, không gọi suspend, không bắn navigation/event, không mutate external state.
- One-time event không nằm trong `BaseMviViewModel`; navigation/dialog/toast nên được xử lý ở UI layer hoặc tách bằng contract riêng khi thật sự cần.
- Initial state được inject, không hardcode trong ViewModel.

Tài liệu chi tiết: [`docs/mvi-architecture.md`](docs/mvi-architecture.md).

## Data Layer

### Repository Pattern

Repository ưu tiên trả về `Flow<Result<T>>` hoặc suspend API rõ nghĩa theo use case:

```kotlin
interface XxxRepository {
    fun getData(): Flow<Result<List<XxxDtoModel>>>
}
```

Implementation nên chạy IO bằng `flowOn(Dispatchers.IO)` hoặc được gọi từ context phù hợp.

### Model

| Loại | Naming | Dùng ở |
|------|--------|--------|
| DTO | `{Entity}DtoModel` | Repository / Data layer |
| UI | `{Entity}UIModel` hoặc `{Entity}Ui` | ViewModel / Fragment |

Mapping qua extension:

```kotlin
fun XxxDtoModel.toPresentation(): XxxUIModel
```

## Dependency Injection

Project đã chuyển từ Koin sang Hilt.

| Module | Nội dung |
|--------|----------|
| `CoreModule` | Firebase RemoteConfig, DataStore, config core |
| `NetworkModule` | Moshi, OkHttp, Retrofit, ApiInterface |
| `DatabaseModule` | Room, DAOs |
| `RepositoryModule` | Repository bindings |
| `PlatformModule` | Firebase Analytics và service nền tảng |
| `InitialStateModule` | Initial UI state cho các MVI ViewModel |

Quy tắc thêm dependency mới:

- ViewModel dùng `@HiltViewModel` và constructor `@Inject`.
- Repository interface bind bằng `@Binds` hoặc `@Provides` trong module phù hợp.
- Initial state của MVI đặt trong `InitialStateModule` để test và thay thế dễ hơn.

## Image Loading

Glide được cấu hình tập trung qua `PionGlideModule` để quản lý memory cache, bitmap pool và disk cache. Không cấu hình cache rải rác trong từng màn hình nếu không có lý do cụ thể.

Khi load ảnh ở UI, ưu tiên helper/extension sẵn có của project để giữ placeholder, error image và lifecycle behavior nhất quán.

## Luồng Điều Hướng

```text
Splash ──→ Language (lần đầu) ──→ Onboard ──→ Home
Splash ──→ Home (đã dùng)
Home ──→ Setting ──→ ChangeLanguage
```

## Quy Tắc Bắt Buộc

| Quy tắc | Đúng | Sai |
|---------|------|-----|
| Click listener | `view.setPreventDoubleClick { }` | `view.setOnClickListener { }` |
| Show dialog | `safeShowDialog(dialog)` | `dialog.show(...)` trực tiếp |
| Fragment params | `arguments` Bundle / shared ViewModel | Constructor params |
| Adapter listener | `adapter.setListener(this)` | Constructor lambda |
| Navigation | `navigator.navigateTo(actionId)` | `findNavController()` trực tiếp |
| State update MVVM | `setState { copy(...) }` | mutate object state trực tiếp |
| State update MVI | `setIntent(...)` + reducer | đổi state ngoài `reduceUiState()` |

## Hình Ảnh Minh Họa

![Luồng dữ liệu](https://developer.android.com/static/topic/libraries/architecture/images/mad-arch-overview-ui.png)
