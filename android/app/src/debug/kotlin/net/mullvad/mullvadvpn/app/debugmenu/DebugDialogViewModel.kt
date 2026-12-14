package net.mullvad.mullvadvpn.app.debugmenu

import androidx.datastore.core.DataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferences

internal class DebugDialogUiState(
    val prefs: List<DataStorePref>,
    val options: Options,
    val pickerRequest: PickerRequest? = null,
)

internal class PickerRequest(
    val initialSelection: String?,
    val items: List<String>,
    private val deferred: CompletableDeferred<String?>,
) {
    fun select(value: String) {
        deferred.complete(value)
    }

    fun dismiss() {
        deferred.complete(null)
    }
}

internal data class DataStorePref(
    val name: String,
    val value: Any?,
    val displayName: String,
)

internal class DebugDialogViewModel(
    private val dataStore: DataStore<UserPreferences>,
) : ViewModel() {

    private val _pickerRequest = MutableStateFlow<PickerRequest?>(null)

    val uiState =
        combine(dataStore.data, DebugRepository.optionsFlow, _pickerRequest) {
                prefs,
                options,
                pickerRequest ->
                DebugDialogUiState(
                    prefs =
                        UserPreferences::class
                            .java
                            .declaredMethods
                            .filter { !it.isSynthetic && !it.isBridge }
                            .filter { isValidProtoGetter(it.name) }
                            .map {
                                DataStorePref(
                                    name = it.name,
                                    displayName = it.name.substringAfter("get").toSnakeCase(),
                                    value = it.invoke(prefs),
                                )
                            },
                    options = options,
                    pickerRequest = pickerRequest,
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(),
                DebugDialogUiState(prefs = emptyList(), options = Options()),
            )

    private val _uiSideEffect = Channel<UiSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private fun isValidProtoGetter(method: String): Boolean =
        method.startsWith("get") &&
            method != "getDefaultInstance" &&
            !method.endsWith("Bytes") &&
            !method.endsWith("Value")

    fun onOptionClick(option: DataStorePref) = viewModelScope.launch {
        val setter = option.name.replaceFirst("get", "set")

        when (val value = option.value) {
            is Int -> {
                val newValue = CompletableDeferred<Int>()
                _uiSideEffect.send(UiSideEffect.SupplyIntInput(newValue))
                val input = newValue.await()
                dataStore.setOption(setter = setter, clazz = Int::class.java, value = input)
            }
            Long -> {
                val newValue = CompletableDeferred<Long>()
                _uiSideEffect.send(UiSideEffect.SupplyLongInput(newValue))
                val input = newValue.await()
                dataStore.setOption(setter = setter, clazz = Long::class.java, value = input)
            }
            is String -> {
                val newValue = CompletableDeferred<String>()
                _uiSideEffect.send(UiSideEffect.SupplyTextInput(newValue))
                val input = newValue.await()
                dataStore.setOption(setter = setter, clazz = String::class.java, value = input)
            }
            is Boolean -> {
                dataStore.setOption(setter = setter, clazz = Boolean::class.java, value = !value)
            }
            is Enum<*> -> {
                val variants = value.javaClass.enumConstants!!.associateBy { it.toString() }
                val input =
                    awaitStringPick(
                        initialSelection = value.toString(),
                        items = variants.keys.toList(),
                    )

                if (input != null) {
                    val pickedVariant = variants.getValue(input)
                    dataStore.setOption(
                        setter = setter,
                        clazz = value::class.java,
                        value = pickedVariant,
                    )
                }
            }
        }
    }

    fun updateToggleableOption(option: ToggleableOption, value: Boolean) {
        DebugRepository.update { current ->
            Options(current).also {
                it[option] = value
            }
        }
    }

    sealed interface UiSideEffect {
        data class SupplyTextInput(val input: CompletableDeferred<String>) :
            DebugDialogViewModel.UiSideEffect

        data class SupplyLongInput(val input: CompletableDeferred<Long>) :
            DebugDialogViewModel.UiSideEffect

        data class SupplyIntInput(val input: CompletableDeferred<Int>) :
            DebugDialogViewModel.UiSideEffect
    }

    private suspend fun awaitStringPick(
        initialSelection: String?,
        items: List<String>,
    ): String? {
        val deferred = CompletableDeferred<String?>()
        _pickerRequest.value =
            PickerRequest(initialSelection = initialSelection, items = items, deferred = deferred)
        return try {
            deferred.await()
        } finally {
            _pickerRequest.value = null
        }
    }
}

private suspend fun DataStore<UserPreferences>.setOption(
    setter: String,
    clazz: Class<*>,
    value: Any,
) {
    updateData { prefs ->
        val builder = prefs.toBuilder()
        val method = builder::class.java.getMethod(setter, clazz)
        method.invoke(builder, value)
        builder.build()
    }
}

private val SNAKE_CASE_REGEX = Regex("(?<=[a-z0-9])[A-Z]|(?<=[A-Z])[A-Z](?=[a-z])")

fun String.toSnakeCase(): String = SNAKE_CASE_REGEX.replace(this) { "_${it.value}" }.lowercase()
