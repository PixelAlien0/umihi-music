package ca.ilianokokoro.umihi.music.ui.components.bottomsheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.models.enums.Privacy
import ca.ilianokokoro.umihi.music.ui.components.SheetHeader
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButton
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButtonSize
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUButtonVariant
import ca.ilianokokoro.umihi.music.ui.components.materialu.MaterialUInput
import ca.ilianokokoro.umihi.music.ui.components.materialu.dropdown.ComboBoxItem
import ca.ilianokokoro.umihi.music.ui.components.materialu.dropdown.MaterialUComboBox
import ca.ilianokokoro.umihi.music.ui.icons.playlist_add
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistCreationBottomSheet(
    onConfirm: (title: String, description: String, privacy: Privacy, isLocal: Boolean) -> Unit,
    onClose: () -> Unit,
    initialTitle: String = "",
    initialDescription: String = "",
    initialPrivacy: Privacy = Privacy.PRIVATE,
    isEditMode: Boolean = false,
    allowLocalOption: Boolean = false,
    forceLocalOnly: Boolean = false,
) {
    val title = rememberTextFieldState(initialText = initialTitle)
    val description = rememberTextFieldState(initialText = initialDescription)

    var privacy by rememberSaveable { mutableStateOf(initialPrivacy) }
    var privacyExpanded by rememberSaveable { mutableStateOf(false) }
    var isLocal by rememberSaveable { mutableStateOf(forceLocalOnly) }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()

    fun dismiss() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onClose() }
    }

    ModalBottomSheet(
        onDismissRequest = { dismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetHeader(
                icon = playlist_add,
                title = stringResource(
                    if (isEditMode) R.string.edit_playlist else R.string.create_playlist
                ),
            )

            MaterialUInput(
                state = title,
                label = stringResource(R.string.title),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (isLocal || forceLocalOnly) ImeAction.Done else ImeAction.Next
                ),
            )

            if (!isLocal && !forceLocalOnly) {
                MaterialUInput(
                    state = description,
                    label = stringResource(R.string.description),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )

                MaterialUComboBox(
                    value = stringResource(privacy.labelRes),
                    expanded = privacyExpanded,
                    onExpandedChange = { privacyExpanded = it },
                    label = stringResource(R.string.visibility),
                    leadingIcon = privacy.icon,
                    items = Privacy.entries.map { option ->
                        ComboBoxItem(
                            text = stringResource(option.labelRes),
                            icon = option.icon,
                            selected = privacy == option,
                            onClick = { privacy = option },
                        )
                    },
                )
            }

            if (allowLocalOption && !forceLocalOnly && !isEditMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = stringResource(R.string.local_playlist_only))
                    Switch(
                        checked = isLocal,
                        onCheckedChange = { isLocal = it },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                MaterialUButton(
                    onClick = { dismiss() },
                    text = stringResource(R.string.cancel),
                    size = MaterialUButtonSize.Small,
                    variant = MaterialUButtonVariant.Tonal,
                )
                MaterialUButton(
                    onClick = {
                        onConfirm(
                            title.text.toString().trim(),
                            description.text.toString().trim(),
                            privacy,
                            isLocal || forceLocalOnly,
                        )
                        dismiss()
                    },
                    text = stringResource(if (isEditMode) R.string.save else R.string.create),
                    enabled = title.text.isNotBlank(),
                    size = MaterialUButtonSize.Small,
                    variant = MaterialUButtonVariant.Filled,
                )
            }
        }
    }
}