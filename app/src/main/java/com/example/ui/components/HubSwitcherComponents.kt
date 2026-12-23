package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.HubCatalog
import com.example.data.model.HubCityPreset
import com.example.data.model.HubProfile
import com.example.ui.theme.semanticColors
import java.util.Locale

@Composable
fun HubSwitcherDialog(
  hubs: List<HubProfile>,
  activeHub: HubProfile,
  onSelectHub: (String) -> Unit,
  onSaveHub: (HubProfile) -> Unit,
  onDeleteHub: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var showEditorForm by remember { mutableStateOf(false) }
  var editingHubId by remember { mutableStateOf<String?>(null) }

  var hubName by remember { mutableStateOf("") }
  var hubCode by remember { mutableStateOf("") }
  var hubCity by remember { mutableStateOf("") }
  var hubState by remember { mutableStateOf("") }
  var hubAddress by remember { mutableStateOf("") }
  var hubLatText by remember { mutableStateOf("") }
  var hubLngText by remember { mutableStateOf("") }
  var formError by remember { mutableStateOf<String?>(null) }

  val openNewHubForm: (HubCityPreset?) -> Unit = { preset ->
    editingHubId = null
    formError = null
    if (preset != null) {
      val cleanCode = if (hubs.any { it.code.equals(preset.codePrefix, ignoreCase = true) }) {
        HubCatalog.suggestNextHubCode(hubs, preset.city)
      } else {
        preset.codePrefix
      }
      hubName = preset.name
      hubCode = cleanCode
      hubCity = preset.city
      hubState = preset.state
      hubAddress = "${preset.name}, ${preset.city}, ${preset.state}"
      hubLatText = String.format(Locale.US, "%.4f", preset.latitude)
      hubLngText = String.format(Locale.US, "%.4f", preset.longitude)
    } else {
      val blr = HubCatalog.cityPresets.getOrNull(1)
      hubName = ""
      hubCode = HubCatalog.suggestNextHubCode(hubs)
      hubCity = ""
      hubState = ""
      hubAddress = ""
      hubLatText = String.format(Locale.US, "%.4f", blr?.latitude ?: HubCatalog.DEFAULT_HUB_LAT)
      hubLngText = String.format(Locale.US, "%.4f", blr?.longitude ?: HubCatalog.DEFAULT_HUB_LNG)
    }
    showEditorForm = true
  }

  val openEditHubForm: (HubProfile) -> Unit = { target ->
    editingHubId = target.id
    formError = null
    hubName = target.name
    hubCode = target.code
    hubCity = target.city
    hubState = target.state
    hubAddress = target.address
    hubLatText = String.format(Locale.US, "%.4f", target.latitude)
    hubLngText = String.format(Locale.US, "%.4f", target.longitude)
    showEditorForm = true
  }

  val applyCityPreset: (HubCityPreset) -> Unit = { preset ->
    formError = null
    hubName = preset.name
    if (editingHubId == null) {
      hubCode = if (hubs.any { it.code.equals(preset.codePrefix, ignoreCase = true) }) {
        HubCatalog.suggestNextHubCode(hubs, preset.city)
      } else {
        preset.codePrefix
      }
    }
    hubCity = preset.city
    hubState = preset.state
    hubAddress = "${preset.name}, ${preset.city}, ${preset.state}"
    hubLatText = String.format(Locale.US, "%.4f", preset.latitude)
    hubLngText = String.format(Locale.US, "%.4f", preset.longitude)
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(22.dp),
      shadowElevation = 8.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 24.dp)
        .heightIn(max = 640.dp)
        .testTag("hub_switcher_dialog"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Dialog Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = CircleShape,
              modifier = Modifier.size(38.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.Hub,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Distribution Hubs",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Each hub keeps separate routes, shops, orders & stock",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("hub_switcher_close_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close hubs dialog",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          hubs.forEach { hub ->
            val isActive = HubCatalog.belongsToHub(hub.id, activeHub.id)
            val isProtectedDefault = hub.isDefault || hub.id == HubCatalog.DEFAULT_HUB_ID
            Surface(
              color = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
              },
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                },
              ),
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                  onSelectHub(hub.id)
                  onDismiss()
                }
                .testTag("hub_item_${hub.id}"),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.LocationOn,
                  contentDescription = if (isActive) "Active hub" else "Hub location",
                  tint = if (isActive) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
                  modifier = Modifier.size(22.dp),
                )

                Column(
                  modifier = Modifier.weight(1f),
                  verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = hub.name,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                      } else {
                        MaterialTheme.colorScheme.onSurface
                      },
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                      color = MaterialTheme.colorScheme.secondaryContainer,
                      shape = RoundedCornerShape(6.dp),
                    ) {
                      Text(
                        text = hub.code.ifBlank { "HUB" },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                      )
                    }
                  }

                  val locationText = listOf(hub.city, hub.state)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                    .ifBlank { hub.address.ifBlank { "Regional Hub" } }
                  Text(
                    text = String.format(
                      Locale.US,
                      "%s • %.3f, %.3f",
                      locationText,
                      hub.latitude,
                      hub.longitude,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(
                    onClick = { openEditHubForm(hub) },
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("hub_edit_${hub.id}"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Edit,
                      contentDescription = "Edit ${hub.name}",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(19.dp),
                    )
                  }
                  if (!isProtectedDefault) {
                    IconButton(
                      onClick = {
                        if (editingHubId == hub.id) {
                          showEditorForm = false
                          editingHubId = null
                        }
                        onDeleteHub(hub.id)
                      },
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hub_delete_${hub.id}"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete ${hub.name}",
                        tint = MaterialTheme.semanticColors.danger,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }
                }
              }
            }
          }

          if (!showEditorForm) {
            OutlinedButton(
              onClick = { openNewHubForm(null) },
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("hub_add_toggle_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Add Regional Hub",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }

          AnimatedVisibility(visible = showEditorForm) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = if (editingHubId != null) "Edit Hub Details" else "Create New Hub",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  TextButton(
                    onClick = {
                      showEditorForm = false
                      editingHubId = null
                      formError = null
                    },
                  ) {
                    Text("Cancel")
                  }
                }

                Text(
                  text = "Quick City Presets",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  HubCatalog.cityPresets.forEach { preset ->
                    val selected = hubCity.equals(preset.city, ignoreCase = true)
                    StandardFilterChip(
                      label = preset.city,
                      selected = selected,
                      onClick = { applyCityPreset(preset) },
                      selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                      selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.testTag("hub_preset_chip_${preset.codePrefix}"),
                    )
                  }
                }

                OutlinedTextField(
                  value = hubName,
                  onValueChange = {
                    hubName = it
                    formError = null
                  },
                  label = { Text("Hub Name") },
                  placeholder = { Text("e.g. Bengaluru Hub") },
                  singleLine = true,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hub_name_input"),
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = hubCode,
                    onValueChange = {
                      hubCode = it.uppercase(Locale.US)
                      formError = null
                    },
                    label = { Text("Hub Code") },
                    placeholder = { Text("HUB-BLR") },
                    singleLine = true,
                    modifier = Modifier
                      .weight(0.9f)
                      .testTag("hub_code_input"),
                  )
                  OutlinedTextField(
                    value = hubCity,
                    onValueChange = {
                      hubCity = it
                      formError = null
                    },
                    label = { Text("City") },
                    placeholder = { Text("Bengaluru") },
                    singleLine = true,
                    modifier = Modifier
                      .weight(1.1f)
                      .testTag("hub_city_input"),
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = hubState,
                    onValueChange = {
                      hubState = it
                      formError = null
                    },
                    label = { Text("State") },
                    placeholder = { Text("Karnataka") },
                    singleLine = true,
                    modifier = Modifier
                      .weight(1f)
                      .testTag("hub_state_input"),
                  )
                  OutlinedTextField(
                    value = hubAddress,
                    onValueChange = {
                      hubAddress = it
                      formError = null
                    },
                    label = { Text("Hub Address") },
                    placeholder = { Text("Peenya / Depot Area") },
                    singleLine = true,
                    modifier = Modifier
                      .weight(1.2f)
                      .testTag("hub_address_input"),
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = hubLatText,
                    onValueChange = {
                      hubLatText = it
                      formError = null
                    },
                    label = { Text("Origin Latitude") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                      .weight(1f)
                      .testTag("hub_lat_input"),
                  )
                  OutlinedTextField(
                    value = hubLngText,
                    onValueChange = {
                      hubLngText = it
                      formError = null
                    },
                    label = { Text("Origin Longitude") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                      .weight(1f)
                      .testTag("hub_lng_input"),
                  )
                }

                if (formError != null) {
                  Text(
                    text = formError!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.semanticColors.danger,
                    fontWeight = FontWeight.SemiBold,
                  )
                }

                Button(
                  onClick = {
                    val cleanName = hubName.trim()
                    val cleanCity = hubCity.trim()
                    val cleanState = hubState.trim()
                    val cleanCode = hubCode.trim().uppercase(Locale.US)
                      .ifBlank { HubCatalog.suggestNextHubCode(hubs, cleanCity) }
                    val parsedLat = hubLatText.trim().toDoubleOrNull()
                    val parsedLng = hubLngText.trim().toDoubleOrNull()

                    when {
                      cleanName.length < 2 -> formError = "Enter a hub name"
                      cleanCity.isBlank() -> formError = "Enter a city name"
                      parsedLat == null || parsedLat !in -85.0..85.0 ->
                        formError = "Enter valid latitude (-85 to 85)"
                      parsedLng == null || parsedLng !in -180.0..180.0 ->
                        formError = "Enter valid longitude (-180 to 180)"
                      else -> {
                        val existing = editingHubId?.let { targetId ->
                          hubs.firstOrNull { it.id == targetId }
                        }
                        val resolvedId = existing?.id
                          ?: HubCatalog.generateHubId(cleanCity, cleanName)
                        val profile = HubProfile(
                          id = resolvedId,
                          userId = existing?.userId.orEmpty(),
                          name = cleanName.take(64),
                          code = cleanCode.take(16),
                          city = cleanCity.take(48),
                          state = cleanState.take(48),
                          address = hubAddress.trim().ifBlank {
                            listOf(cleanName, cleanCity, cleanState).filter { it.isNotBlank() }.joinToString(", ")
                          }.take(160),
                          latitude = parsedLat,
                          longitude = parsedLng,
                          isDefault = resolvedId == HubCatalog.DEFAULT_HUB_ID,
                          updatedAtMillis = System.currentTimeMillis(),
                        )
                        onSaveHub(profile)
                        if (editingHubId == null) {
                          onSelectHub(profile.id)
                        }
                        showEditorForm = false
                        editingHubId = null
                        formError = null
                        onDismiss()
                      }
                    }
                  },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("hub_save_button"),
                ) {
                  Text(
                    text = if (editingHubId != null) "Save Hub Changes" else "Create & Switch to Hub",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
