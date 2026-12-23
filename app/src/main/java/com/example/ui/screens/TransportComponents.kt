package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RoundaboutLeft
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Straight
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.TurnSlightLeft
import androidx.compose.material.icons.rounded.TurnSlightRight
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DeliveryRoute
import com.example.data.model.RoutesCatalog
import com.example.data.remote.NavigationRouteResult
import com.example.data.remote.TurnStep
import com.example.ui.components.HomelyHeaderIconButton
import com.example.ui.components.HomelyModuleTopBar
import com.example.ui.components.NavigationMapPin
import com.example.ui.components.RealOsmMapView
import com.example.ui.components.StandardCompactSearchBar
import com.example.ui.components.StandardFilterChip
import com.example.ui.components.StopPinState
import com.example.ui.components.formatDistanceShort
import com.example.ui.components.formatInr
import com.example.ui.theme.RouteColorPalette
import com.example.ui.theme.semanticColors
import java.util.Locale

@Composable
fun TransportTopBar(
  partnerTitle: String,
  hubSubtitle: String,
  pendingCount: Int,
  showSearch: Boolean,
  searchQuery: String,
  onToggleSearch: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onNotificationsClick: () -> Unit,
  onProfileSyncClick: () -> Unit,
  showInlineSearchBar: Boolean = true,
  onHubClick: (() -> Unit)? = null,
  subtitle: String? = "$partnerTitle • $pendingCount pending",
  modifier: Modifier = Modifier,
) {
  HomelyModuleTopBar(
    title = "Transport",
    hubName = hubSubtitle,
    onHubClick = onHubClick,
    hubTestTag = "transport_hub_pill",
    subtitle = subtitle,
    onSearchClick = onToggleSearch,
    isSearchActive = showSearch,
    searchTestTag = "transport_search_button",
    searchContentDescription = "Search route stops",
    notificationCount = pendingCount,
    onNotificationsClick = onNotificationsClick,
    notificationsTestTag = "transport_notifications_button",
    notificationsContentDescription = "Pending delivery stops",
    onSyncClick = onProfileSyncClick,
    syncTestTag = "transport_profile_sync_button",
    syncIcon = Icons.Rounded.Person,
    syncContentDescription = "Sync & Partner Account",
    modifier = modifier,
    bottomContent = if (showInlineSearchBar && showSearch) {
      {
        TransportSearchBar(
          showSearch = showSearch,
          searchQuery = searchQuery,
          onSearchQueryChange = onSearchQueryChange,
          barModifier = Modifier,
        )
      }
    } else {
      null
    },
  )
}

@Composable
fun TransportSearchBar(
  showSearch: Boolean,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  barModifier: Modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
) {
  AnimatedVisibility(visible = showSearch, modifier = modifier) {
    StandardCompactSearchBar(
      query = searchQuery,
      onQueryChange = onSearchQueryChange,
      placeholder = "Filter stops by shop name, code, or order...",
      fieldTestTag = "transport_search_input",
      containerColor = MaterialTheme.colorScheme.surface,
      modifier = barModifier,
    )
  }
}

@Composable
fun ActiveRouteTriggerCard(
  route: DeliveryRoute?,
  stopCount: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(16.dp),
    shadowElevation = 2.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    modifier = modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(16.dp))
      .clickable(onClick = onClick)
      .testTag("transport_route_selector"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        color = MaterialTheme.colorScheme.primary,
        shape = RoundedCornerShape(11.dp),
        modifier = Modifier.size(38.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.AltRoute,
            contentDescription = "Active Route",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(4.dp),
          ) {
            Text(
              text = "ACTIVE ROUTE",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          Text(
            text = route?.id ?: "ALL ROUTES",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = route?.name ?: "Select Delivery Route",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(999.dp),
        ) {
          Text(
            text = "$stopCount stops",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
        Icon(
          imageVector = Icons.Rounded.ExpandMore,
          contentDescription = "Switch delivery route",
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun VehicleProgressCard(
  planState: TransportRoutePlanState,
  onEditVehicleClick: (() -> Unit)? = null,
  onEditRouteClick: ((DeliveryRoute) -> Unit)? = null,
  onSelectRouteClick: ((String) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val route = planState.selectedRoute
  var isExpanded by rememberSaveable(planState.selectedRouteId) { mutableStateOf(false) }
  val cardInteractionSource = remember { MutableInteractionSource() }
  val chevronRotation by animateFloatAsState(
    targetValue = if (isExpanded) 180f else 0f,
    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
    label = "transport_vehicle_chevron",
  )
  val completionFraction = (planState.completionPercent / 100f).coerceIn(0f, 1f)
  val animatedCompletionFraction by animateFloatAsState(
    targetValue = completionFraction,
    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
    label = "transport_vehicle_closed_progress",
  )
  val vehicleSummary = parseVehicleSummary(route?.vehicle.orEmpty())
  val nextStopLabel = planState.activeTargetStop?.let {
    "Stop ${it.formattedStopNum} (${it.shortShopName})"
  } ?: if (planState.totalStops > 0) "All Stops Done" else "No Stops"

  val headerTitle = when {
    planState.isAllRoutesMode -> "All Vehicle Fleet (${planState.fleetSummaries.size} Routes)"
    planState.isUnallocatedMode -> "Unassigned Queue"
    else -> vehicleSummary.modelName
  }

  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    shadowElevation = 2.dp,
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(
        interactionSource = cardInteractionSource,
        indication = null,
      ) { isExpanded = !isExpanded }
      .testTag("transport_vehicle_details_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(
            start = 10.dp,
            end = 10.dp,
            top = 10.dp,
            bottom = if (isExpanded) 10.dp else 8.dp,
          ),
      ) {
        // Always visible collapsed header: vehicle/fleet name + stop completion summary + chevron
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = MaterialTheme.colorScheme.secondary,
              shape = CircleShape,
              modifier = Modifier.size(32.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.LocalShipping,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSecondary,
                  modifier = Modifier.size(17.dp),
                )
              }
            }
            Text(
              text = headerTitle,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
          }

          Spacer(modifier = Modifier.width(6.dp))

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "${planState.completedCount}/${planState.totalStops} Stops • ${planState.completionPercent}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
              )
            }
            Icon(
              imageVector = Icons.Rounded.ExpandMore,
              contentDescription = if (isExpanded) "Collapse vehicle details" else "Expand vehicle details",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier
                .size(20.dp)
                .rotate(chevronRotation),
            )
          }
        }

        AnimatedVisibility(
          visible = isExpanded,
          enter = expandVertically(
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Top,
          ) + fadeIn(animationSpec = tween(durationMillis = 180)),
          exit = shrinkVertically(
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Top,
          ) + fadeOut(animationSpec = tween(durationMillis = 140)),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 8.dp)
              .testTag("transport_vehicle_details_expanded"),
            verticalArrangement = Arrangement.spacedBy(7.dp),
          ) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

          if (planState.isAllRoutesMode && planState.fleetSummaries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              planState.fleetSummaries.forEach { summary ->
                val spec = RouteColorPalette.specForIndex(summary.route.colorIndex)
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, spec.primary.copy(alpha = 0.35f)),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transport_fleet_vehicle_row_${summary.route.id}"),
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Box(
                      modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(spec.primary),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                      Text(
                        text = summary.route.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      val plateSuffix = summary.vehicleSummary.plateNumber
                        .takeIf { it.isNotBlank() }
                        ?.let { " ($it)" }
                        .orEmpty()
                      Text(
                        text = "${summary.vehicleSummary.modelName}$plateSuffix • ${summary.route.driverName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    Surface(
                      color = spec.primary.copy(alpha = 0.14f),
                      shape = RoundedCornerShape(999.dp),
                      modifier = if (onSelectRouteClick != null) {
                        Modifier
                          .clip(RoundedCornerShape(999.dp))
                          .clickable { onSelectRouteClick(summary.route.id) }
                          .testTag("transport_fleet_focus_${summary.route.id}")
                      } else {
                        Modifier
                      },
                    ) {
                      Text(
                        text = "${summary.completedCount}/${summary.totalStops} • Focus",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = spec.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      )
                    }
                    if (onEditRouteClick != null) {
                      Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        shape = CircleShape,
                        modifier = Modifier
                          .minimumInteractiveComponentSize()
                          .size(30.dp)
                          .clip(CircleShape)
                          .clickable { onEditRouteClick(summary.route) }
                          .testTag("transport_fleet_edit_${summary.route.id}"),
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit ${summary.route.name} vehicle details",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          } else if (planState.isUnallocatedMode) {
            Text(
              text = "Shops shown here are not assigned to any vehicle route yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.Top,
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = vehicleSummary.plateNumber.ifBlank { "Plate number not set" },
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                  )
                  Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      text = vehicleSummary.vehicleTypeTag,
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.secondary,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
                if (vehicleSummary.extraDetails.isNotBlank()) {
                  Text(
                    text = vehicleSummary.extraDetails,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Text(
                  text = "Driver: ${route?.driverName ?: "Assigned"} | ${route?.dispatchWindow ?: "Morning Run"}",
                  style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Column(horizontalAlignment = Alignment.End) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  if (onEditVehicleClick != null) {
                    Surface(
                      color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                      shape = CircleShape,
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onEditVehicleClick)
                        .testTag("transport_edit_vehicle_button"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(
                          imageVector = Icons.Rounded.Edit,
                          contentDescription = "Edit vehicle and driver details",
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    }
                  }
                  Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      text = route?.id?.substringBefore("-") ?: "ROUTE",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                  text = route?.stagingBay ?: "Bay #03",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                )
              }
            }
          }

          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(7.dp),
              verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Storefront,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(15.dp),
                    )
                    val settledSuffix = if (planState.undeliveredCount > 0) {
                      " (${planState.undeliveredCount} Undel.)"
                    } else {
                      ""
                    }
                    Text(
                      text = "${planState.completedCount} of ${planState.totalStops} Stops Completed$settledSuffix",
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                  Text(
                    text = "${planState.completionPercent}% • ${planState.estimatedFinishText}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                LinearProgressIndicator(
                  progress = { (planState.completionPercent / 100f).coerceIn(0f, 1f) },
                  color = MaterialTheme.colorScheme.primary,
                  trackColor = MaterialTheme.colorScheme.surfaceVariant,
                  strokeCap = StrokeCap.Round,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = RoundedCornerShape(9.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                  shadowElevation = 1.dp,
                  modifier = Modifier.weight(1f),
                ) {
                  Column(
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      text = "Cash to Collect",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = formatInr(planState.cashToCollect),
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.secondary,
                    )
                  }
                }

                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = RoundedCornerShape(9.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                  shadowElevation = 1.dp,
                  modifier = Modifier.weight(1f),
                ) {
                  Column(
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    val activeFleetCount = planState.fleetSummaries.count { it.pendingCount > 0 }
                    Text(
                      text = if (planState.isAllRoutesMode) "Active Vehicles" else "Next Destination",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = if (planState.isAllRoutesMode) {
                        "$activeFleetCount of ${planState.fleetSummaries.size} Routes"
                      } else {
                        nextStopLabel
                      },
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

      AnimatedVisibility(
        visible = !isExpanded,
        enter = expandVertically(
          animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
          expandFrom = Alignment.Bottom,
        ) + fadeIn(animationSpec = tween(durationMillis = 160)),
        exit = shrinkVertically(
          animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
          shrinkTowards = Alignment.Bottom,
        ) + fadeOut(animationSpec = tween(durationMillis = 120)),
      ) {
        val barColor = if (planState.completionPercent >= 100 && planState.totalStops > 0) {
          MaterialTheme.semanticColors.success
        } else {
          MaterialTheme.colorScheme.primary
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .semantics {
              progressBarRangeInfo = ProgressBarRangeInfo(completionFraction, 0f..1f)
              contentDescription = "${planState.completedCount} of ${planState.totalStops} deliveries completed"
            }
            .testTag("transport_vehicle_closed_progress_bar"),
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth(animatedCompletionFraction)
              .fillMaxHeight()
              .background(barColor),
          )
        }
      }
    }
  }
}

@Composable
fun StopFilterChipsRow(
  selectedFilter: TransportStopFilter,
  totalCount: Int,
  pendingCount: Int,
  completedCount: Int,
  onSelectFilter: (TransportStopFilter) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    TransportStopFilter.entries.forEach { filter ->
      val selected = selectedFilter == filter
      val count = when (filter) {
        TransportStopFilter.ALL -> totalCount
        TransportStopFilter.PENDING -> pendingCount
        TransportStopFilter.COMPLETED -> completedCount
      }
      StandardFilterChip(
        label = "${filter.label} ($count)",
        selected = selected,
        onClick = { onSelectFilter(filter) },
        modifier = Modifier.testTag("transport_filter_${filter.name.lowercase()}"),
      )
    }
  }
}

@Composable
fun TransportMapCard(
  planState: TransportRoutePlanState,
  routeGeometry: NavigationRouteResult?,
  routes: List<DeliveryRoute>,
  selectedPinShopId: String?,
  userLatitude: Double?,
  userLongitude: Double?,
  followUserLocation: Boolean,
  recenterTrigger: Int,
  fitBoundsTrigger: Int,
  hasLocationPermission: Boolean,
  focusShopTrigger: Int = 0,
  onRecenterUserClick: () -> Unit,
  onToggleFullscreenOrFitClick: () -> Unit,
  onPinSelected: (String) -> Unit,
  onDirectionsBannerClick: () -> Unit,
  onLaunchExternalMapsClick: () -> Unit,
  defaultHubLatitude: Double? = null,
  defaultHubLongitude: Double? = null,
  modifier: Modifier = Modifier,
) {
  val activeStop = planState.activeTargetStop
  val focusedAllRoutesStop = remember(planState.isAllRoutesMode, planState.stops, selectedPinShopId) {
    if (planState.isAllRoutesMode && selectedPinShopId != null) {
      planState.stops.firstOrNull { it.shop.id == selectedPinShopId }
    } else {
      null
    }
  }
  val navPins = planState.stops.map { stop ->
    val distText = if (stop.isActiveTarget && !planState.isAllRoutesMode && routeGeometry != null && routeGeometry.activeLegDistanceMeters > 0) {
      formatDistanceShort(routeGeometry.activeLegDistanceMeters)
    } else if (stop.distanceFromUserMeters != null) {
      formatDistanceShort(stop.distanceFromUserMeters)
    } else {
      ""
    }
    NavigationMapPin(
      shop = stop.shop,
      stopNumber = stop.stopNumber,
      state = when {
        stop.isCompleted -> StopPinState.COMPLETED
        stop.isActiveTarget -> StopPinState.ACTIVE_TARGET
        else -> StopPinState.UPCOMING
      },
      distanceLabel = distText,
      routeColorSpec = if (planState.isAllRoutesMode) {
        RouteColorPalette.specForIndex(stop.routeColorIndex)
      } else {
        null
      },
    )
  }

  val firstStep: TurnStep? = if (planState.isAllRoutesMode) null else routeGeometry?.activeLegSteps?.firstOrNull()
  val legDistanceStr = when {
    !planState.isAllRoutesMode && routeGeometry != null && routeGeometry.activeLegDistanceMeters > 0 ->
      formatDistanceShort(routeGeometry.activeLegDistanceMeters)
    activeStop?.distanceFromUserMeters != null ->
      formatDistanceShort(activeStop.distanceFromUserMeters)
    else -> "Ready"
  }
  val legSummaryPill = when {
    planState.isAllRoutesMode && focusedAllRoutesStop != null ->
      "${focusedAllRoutesStop.routeName.substringBefore(":")} • Stop ${focusedAllRoutesStop.formattedStopNum} (${focusedAllRoutesStop.shortShopName})"
    planState.isAllRoutesMode ->
      "${planState.fleetSummaries.size} Vehicle Routes • ${planState.completedCount}/${planState.totalStops} Stops"
    planState.isUnallocatedMode ->
      "Unassigned • ${planState.totalStops} Shops"
    activeStop != null && routeGeometry != null && routeGeometry.activeLegDistanceMeters > 0 ->
      "Stop ${activeStop.formattedStopNum} • ${formatEtaSummary(routeGeometry.activeLegDistanceMeters, routeGeometry.activeLegDurationSeconds)}"
    activeStop != null ->
      "Next: Stop ${activeStop.formattedStopNum} • ${activeStop.shortShopName}"
    else ->
      "All ${planState.totalStops} Stops Completed"
  }

  val instructionTitle = when {
    planState.isAllRoutesMode && focusedAllRoutesStop != null ->
      "Stop ${focusedAllRoutesStop.formattedStopNum}: ${focusedAllRoutesStop.shop.name}"
    planState.isAllRoutesMode ->
      "All ${planState.fleetSummaries.size} Vehicle Routes Shown"
    planState.isUnallocatedMode ->
      "${planState.totalStops} Unassigned Shops"
    activeStop == null -> "All route stops completed!"
    firstStep != null && firstStep.instruction.isNotBlank() -> firstStep.instruction
    else -> "Head toward ${activeStop.shop.name}"
  }
  val instructionSub = when {
    planState.isAllRoutesMode && focusedAllRoutesStop != null ->
      "${focusedAllRoutesStop.routeName} • ${focusedAllRoutesStop.shop.address}"
    planState.isAllRoutesMode ->
      "${planState.pendingCount} pending stops across routes • Tap a pin or route"
    planState.isUnallocatedMode ->
      "Assign stops to a vehicle route in Route Planning"
    activeStop == null -> "Return to Dispatch Hub"
    firstStep != null && firstStep.distanceMeters > 0 ->
      "In ${formatDistanceShort(firstStep.distanceMeters)} • Stop ${activeStop.formattedStopNum}: ${activeStop.shortShopName}"
    !hasLocationPermission -> "Tap GPS button for live turn-by-turn directions"
    else -> "$legDistanceStr • ${activeStop.shop.address}"
  }

  Card(
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.5.dp),
    modifier = modifier
      .fillMaxWidth()
      .height(260.dp),
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      RealOsmMapView(
        shops = planState.stops.map { it.shop },
        routes = routes,
        selectedRouteId = planState.selectedRouteId,
        selectedShopId = selectedPinShopId ?: if (planState.isAllRoutesMode) null else activeStop?.shop?.id,
        showPolylines = true,
        userLatitude = userLatitude,
        userLongitude = userLongitude,
        recenterUserTrigger = recenterTrigger,
        fitBoundsTrigger = fitBoundsTrigger,
        navigationPins = navPins,
        activeLegPolyline = if (planState.isAllRoutesMode) emptyList() else routeGeometry?.activeLegGeometry.orEmpty(),
        upcomingRoutePolyline = if (planState.isAllRoutesMode) emptyList() else routeGeometry?.upcomingGeometry.orEmpty(),
        followUserLocation = followUserLocation,
        showBuiltInZoomControls = false,
        fitBoundsIncludesUser = !planState.isAllRoutesMode,
        focusShopTrigger = focusShopTrigger,
        showAllRouteTracks = planState.isAllRoutesMode,
        defaultCenterLat = defaultHubLatitude,
        defaultCenterLng = defaultHubLongitude,
        onPinSelected = onPinSelected,
        modifier = Modifier.fillMaxSize(),
      )

      // Subtle top & bottom gradient scrims for crisp readability
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(64.dp)
          .align(Alignment.TopCenter)
          .background(
            Brush.verticalGradient(
              colors = listOf(Color.Black.copy(alpha = 0.26f), Color.Transparent)
            )
          )
      )

      // Top-left live corridor / priority leg pill
      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        shape = RoundedCornerShape(999.dp),
        shadowElevation = 3.dp,
        modifier = Modifier
          .align(Alignment.TopStart)
          .padding(10.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(if (hasLocationPermission && userLatitude != null) MaterialTheme.semanticColors.success else MaterialTheme.semanticColors.warning),
          )
          Text(
            text = legSummaryPill,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      // Top-right Recenter GPS & Fullscreen Navigation controls
      Column(
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Surface(
          color = if (followUserLocation) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
          shape = RoundedCornerShape(10.dp),
          shadowElevation = 3.dp,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onRecenterUserClick)
            .testTag("transport_recenter_gps_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.MyLocation,
              contentDescription = "Center on my GPS location",
              tint = if (followUserLocation) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(19.dp),
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
          shape = RoundedCornerShape(10.dp),
          shadowElevation = 3.dp,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggleFullscreenOrFitClick)
            .testTag("transport_fullscreen_map_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.Fullscreen,
              contentDescription = "Expand fullscreen navigation map",
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      // Bottom Turn-by-Turn Instruction Banner inside Map
      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(11.dp),
        shadowElevation = 5.dp,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(10.dp)
          .clip(RoundedCornerShape(11.dp))
          .clickable(onClick = onDirectionsBannerClick)
          .testTag("transport_turn_banner"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(32.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = maneuverIconFor(firstStep),
                contentDescription = "Next turn",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(19.dp),
              )
            }
          }

          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = instructionTitle,
              style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 18.sp),
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = instructionSub,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(36.dp)
              .clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onLaunchExternalMapsClick)
              .testTag("transport_external_maps_button"),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
              contentDescription = "Open external Google Maps navigation",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
fun UpcomingStopCard(
  stop: TransportStopItem,
  isSelected: Boolean,
  onCardClick: () -> Unit,
  onCallShop: () -> Unit,
  onMarkDelivered: () -> Unit,
  modifier: Modifier = Modifier,
  activeTargetStopNumber: Int? = null,
  onFocusActiveStop: () -> Unit = {},
  onConfirmArrived: () -> Unit = {},
  onMarkUndelivered: () -> Unit = {},
  tagPrefix: String = "",
) {
  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    shadowElevation = if (stop.isActiveTarget || isSelected) 3.dp else 2.dp,
    border = if (stop.isActiveTarget) {
      BorderStroke(1.6.dp, MaterialTheme.colorScheme.primary)
    } else if (isSelected) {
      BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    },
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onCardClick)
      .testTag("transport_${tagPrefix}upcoming_stop_${stop.stopNumber}"),
  ) {
    Column(
      modifier = Modifier.padding(11.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(9.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color = if (stop.isActiveTarget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape,
            modifier = Modifier.size(30.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = stop.formattedStopNum,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (stop.isActiveTarget) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stop.shop.name,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = stop.shop.shopCode,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text("•", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(
                text = stop.shop.address,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        val activeNumStr = activeTargetStopNumber?.let { String.format(Locale.US, "%02d", it) }
        Surface(
          color = if (stop.isActiveTarget) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(999.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (!stop.isActiveTarget) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(11.dp),
              )
            }
            Text(
              text = when {
                stop.isActiveTarget -> "Next Target"
                activeNumStr != null -> "After #$activeNumStr"
                else -> "Queued"
              },
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = if (stop.isActiveTarget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 9.dp, vertical = 7.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val orderText = if (stop.primaryOrderCode != null) {
            "Order #${stop.primaryOrderCode} • ${stop.totalPacks} Packs"
          } else {
            val distStr = stop.distanceFromUserMeters?.let { " • ${formatDistanceShort(it)}" }.orEmpty()
            "Route Stop #${stop.stopNumber}$distStr"
          }
          Text(
            text = orderText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Icon(
              imageVector = if (stop.isCod) Icons.Rounded.CurrencyRupee else Icons.Rounded.Verified,
              contentDescription = null,
              tint = if (stop.isCod) MaterialTheme.semanticColors.danger else MaterialTheme.semanticColors.success,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = stop.paymentLabel,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = if (stop.isCod) MaterialTheme.semanticColors.danger else MaterialTheme.semanticColors.success,
            )
          }
        }
      }

      if (stop.isActiveTarget || isSelected) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
              .weight(1f)
              .clip(RoundedCornerShape(9.dp))
              .clickable(onClick = onCallShop),
          ) {
            Row(
              modifier = Modifier.padding(vertical = 7.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Call,
                contentDescription = "Call shop",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(15.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Call Shop",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }

          if (stop.isActiveTarget) {
            if (stop.isReadyToCompleteDelivery) {
              Surface(
                color = MaterialTheme.semanticColors.success,
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier
                  .weight(1.4f)
                  .clip(RoundedCornerShape(9.dp))
                  .clickable(onClick = onMarkDelivered)
                  .testTag("transport_${tagPrefix}mark_delivered_${stop.stopNumber}"),
              ) {
                Row(
                  modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.TaskAlt,
                    contentDescription = "Complete Delivery",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = "Complete Delivery",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            } else {
              Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier
                  .weight(1.65f)
                  .clip(RoundedCornerShape(9.dp))
                  .clickable(onClick = onConfirmArrived)
                  .testTag("transport_${tagPrefix}arrived_bypass_${stop.stopNumber}"),
              ) {
                Row(
                  modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = "I have reached the location",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = "I have reached the location",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          } else {
            val activeLabel = activeTargetStopNumber?.let { String.format(Locale.US, "%02d", it) } ?: "Next"
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(9.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
              modifier = Modifier
                .weight(1.4f)
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onFocusActiveStop)
                .testTag("transport_${tagPrefix}locked_stop_${stop.stopNumber}"),
            ) {
              Row(
                modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Lock,
                  contentDescription = "Stop locked until Stop $activeLabel is delivered",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = "Deliver #$activeLabel First",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
        if (stop.isActiveTarget && stop.activeOrders.isNotEmpty()) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(9.dp))
              .clickable(onClick = onMarkUndelivered)
              .testTag("transport_${tagPrefix}mark_undelivered_${stop.stopNumber}"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp, horizontal = 10.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                contentDescription = "Mark shop stop undelivered",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(15.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Shop Closed / Mark Undelivered",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun DeliveredStopCard(
  stop: TransportStopItem,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  tagPrefix: String = "",
) {
  val isUndelivered = stop.isUndelivered
  val accentColor = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.semanticColors.success
  val containerTint = if (isUndelivered) MaterialTheme.colorScheme.errorContainer else MaterialTheme.semanticColors.successContainer

  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(
      width = 1.dp,
      color = if (isUndelivered) accentColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
    ),
    shadowElevation = 2.dp,
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .clickable(onClick = onClick)
      .testTag("transport_${tagPrefix}delivered_stop_${stop.stopNumber}"),
  ) {
    Column(
      modifier = Modifier.padding(11.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color = accentColor,
            shape = CircleShape,
            modifier = Modifier.size(25.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = if (isUndelivered) Icons.Rounded.Close else Icons.Rounded.Check,
                contentDescription = if (isUndelivered) "Undelivered" else "Delivered",
                tint = Color.White,
                modifier = Modifier.size(15.dp),
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stop.shop.name,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (isUndelivered) {
                "${stop.shop.shopCode} • Stop ${stop.formattedStopNum} Undelivered"
              } else {
                "${stop.shop.shopCode} • Stop ${stop.formattedStopNum} Delivered"
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Surface(
          color = containerTint,
          shape = RoundedCornerShape(6.dp),
        ) {
          Text(
            text = if (isUndelivered) "Undelivered" else stop.paymentLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      val noteText = if (isUndelivered) {
        stop.undeliveredReason.ifBlank { stop.podNote }
      } else {
        stop.podNote
      }
      if (noteText.isNotBlank()) {
        Row(
          modifier = Modifier.padding(start = 33.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = if (isUndelivered) Icons.AutoMirrored.Rounded.AssignmentReturn else Icons.Rounded.Edit,
            contentDescription = null,
            tint = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = noteText,
            style = MaterialTheme.typography.bodySmall,
            color = if (isUndelivered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
fun TransportVehicleCompletedCard(
  planState: TransportRoutePlanState,
  onOpenOrderHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val routeLabel = planState.selectedRoute?.name ?: if (planState.isAllRoutesMode) {
    "All Fleet Vehicles"
  } else {
    "Vehicle Route"
  }
  val statsText = buildString {
    append("${planState.deliveredCount} Delivered")
    if (planState.undeliveredCount > 0) {
      append(" • ${planState.undeliveredCount} Undelivered")
    }
    append(" • Saved to Order History")
  }
  Surface(
    color = MaterialTheme.semanticColors.successContainer.copy(alpha = 0.65f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.semanticColors.success.copy(alpha = 0.45f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("transport_vehicle_completed_banner"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = MaterialTheme.semanticColors.success,
          shape = CircleShape,
          modifier = Modifier.size(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.TaskAlt,
              contentDescription = "Vehicle delivery completed",
              tint = Color.White,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "$routeLabel — Delivery Complete",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = statsText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Button(
        onClick = onOpenOrderHistory,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.semanticColors.success),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("transport_open_order_history_btn"),
      ) {
        Icon(
          imageVector = Icons.Rounded.History,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text("View Archived Orders in Order History", fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
fun TransportAwaitingPackingCard(
  awaitingCount: Int,
  onOpenPacking: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onOpenPacking)
      .testTag("transport_awaiting_packing_banner"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.Inventory2,
        contentDescription = "Awaiting packing",
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "$awaitingCount order(s) awaiting Packing",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "Pack orders in Packing to move them into Transport dispatch.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Surface(
        color = MaterialTheme.colorScheme.secondary,
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = "Open Packing",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSecondary,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
      }
    }
  }
}

@Composable
fun TransportActionDock(
  activeStop: TransportStopItem?,
  onCallDispatchClick: () -> Unit,
  onNavigatePrimaryClick: () -> Unit,
  onCompleteStopClick: () -> Unit,
  onConfirmArrivedClick: () -> Unit = {},
  modifier: Modifier = Modifier,
  isAllRoutesMode: Boolean = false,
  totalStops: Int = 0,
) {
  val canOpenMap = activeStop != null || (isAllRoutesMode && totalStops > 0)
  val primaryLabel = when {
    isAllRoutesMode && totalStops > 0 -> "View Fleet Map"
    activeStop != null -> "Start Navigation"
    else -> "Route Complete"
  }

  Surface(
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    shadowElevation = 8.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onCallDispatchClick)
            .testTag("transport_call_dispatch_btn"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.HeadsetMic,
              contentDescription = "Call Dispatch or Driver",
              tint = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(22.dp),
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.primary,
          shape = RoundedCornerShape(12.dp),
          shadowElevation = 3.dp,
          modifier = Modifier
            .weight(1f)
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = canOpenMap, onClick = onNavigatePrimaryClick)
            .testTag("transport_navigate_primary_btn"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxSize()
              .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Navigation,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
              text = primaryLabel,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        val readyToComplete = activeStop?.isReadyToCompleteDelivery == true
        Surface(
          color = if (readyToComplete) MaterialTheme.semanticColors.successContainer else MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(12.dp),
          shadowElevation = 1.dp,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = activeStop != null) {
              if (readyToComplete) onCompleteStopClick() else onConfirmArrivedClick()
            }
            .testTag("transport_complete_stop_btn"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = when {
                activeStop == null -> Icons.Rounded.QrCodeScanner
                readyToComplete -> Icons.Rounded.TaskAlt
                else -> Icons.Rounded.Flag
              },
              contentDescription = if (readyToComplete) "Complete current delivery stop" else "I have reached the location",
              tint = if (readyToComplete) MaterialTheme.semanticColors.success else MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
    }
  }
}

fun maneuverIconFor(step: TurnStep?): ImageVector {
  if (step == null) return Icons.Rounded.TurnSlightRight
  val type = step.maneuverType.lowercase()
  val mod = step.maneuverModifier.lowercase()
  return when {
    type == "arrive" -> Icons.Rounded.Flag
    type == "roundabout" || type == "rotary" -> Icons.Rounded.RoundaboutLeft
    mod == "uturn" -> Icons.Rounded.UTurnLeft
    mod == "left" || mod == "sharp left" -> Icons.Rounded.TurnLeft
    mod == "slight left" -> Icons.Rounded.TurnSlightLeft
    mod == "right" || mod == "sharp right" -> Icons.Rounded.TurnRight
    mod == "slight right" -> Icons.Rounded.TurnSlightRight
    type == "depart" -> Icons.Rounded.Navigation
    else -> Icons.Rounded.Straight
  }
}

@Composable
fun AllRoutesLegendStrip(
  fleetSummaries: List<TransportRouteFleetSummary>,
  onSelectRoute: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .testTag("transport_all_routes_legend"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
  fleetSummaries.forEach { summary ->
      val spec = RouteColorPalette.specForIndex(summary.route.colorIndex)
      Surface(
        color = spec.primary.copy(alpha = 0.12f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, spec.primary.copy(alpha = 0.45f)),
        modifier = Modifier
          .clip(RoundedCornerShape(999.dp))
          .clickable { onSelectRoute(summary.route.id) }
          .testTag("transport_legend_route_${summary.route.id}"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier
              .size(9.dp)
              .clip(CircleShape)
              .background(spec.primary),
          )
          Text(
            text = summary.route.id,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
          )
          Surface(
            color = spec.primary.copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "${summary.completedCount}/${summary.totalStops}",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              fontWeight = FontWeight.Bold,
              color = spec.primary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            )
          }
        }
      }
    }
  }
  }
}

@Composable
fun RouteGroupSectionHeader(
  route: DeliveryRoute,
  completedCount: Int,
  totalCount: Int,
  onSelectRoute: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spec = RouteColorPalette.specForIndex(route.colorIndex)
  val vehicleSummary = parseVehicleSummary(route.vehicle)
  Surface(
    color = spec.primary.copy(alpha = 0.10f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, spec.primary.copy(alpha = 0.35f)),
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onSelectRoute)
      .testTag("transport_route_group_${route.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier
          .size(10.dp)
          .clip(CircleShape)
          .background(spec.primary),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = route.name,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${vehicleSummary.modelName} • ${route.driverName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        color = spec.primary,
        shape = RoundedCornerShape(999.dp),
      ) {
        Text(
          text = "$completedCount/$totalCount • Focus",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = spec.contrastInk,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
  }
}
