package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.semanticColors

/**
 * Standardized 38.dp circular header action inside a 48.dp accessible touch target,
 * optionally adorned with an unread/pending count badge.
 */
@Composable
fun HomelyHeaderIconButton(
  icon: ImageVector,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  containerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
  tint: Color = MaterialTheme.colorScheme.onSurface,
  badgeCount: Int = 0,
  badgeColor: Color = MaterialTheme.colorScheme.error,
) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .size(48.dp)
      .clip(CircleShape)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = containerColor,
      shape = CircleShape,
      modifier = Modifier.size(34.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = contentDescription,
          tint = tint,
          modifier = Modifier.size(18.dp),
        )
      }
    }
    if (badgeCount > 0) {
      Surface(
        color = badgeColor,
        shape = CircleShape,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.surface),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .offset(x = (-3).dp, y = 4.dp)
          .size(17.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = badgeCount.coerceAtMost(99).toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onError,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/**
 * Standardized compact Sync / Queue status pill with a full 48.dp accessible touch target.
 */
@Composable
fun HomelyHeaderSyncPill(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector = Icons.Rounded.Sync,
  contentDescription: String = "Open Phone Queue and Servers",
  isAlertState: Boolean = false,
  isHealthyState: Boolean = false,
) {
  val containerColor = when {
    isAlertState -> MaterialTheme.semanticColors.warningContainer
    isHealthyState -> MaterialTheme.semanticColors.successContainer
    else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
  }
  val contentColor = when {
    isAlertState -> MaterialTheme.semanticColors.warning
    isHealthyState -> MaterialTheme.semanticColors.success
    else -> MaterialTheme.colorScheme.onPrimaryContainer
  }
  val iconTint = when {
    isAlertState -> MaterialTheme.semanticColors.warning
    isHealthyState -> MaterialTheme.semanticColors.success
    else -> MaterialTheme.colorScheme.primary
  }

  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(999.dp))
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = containerColor,
      shape = RoundedCornerShape(999.dp),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = contentDescription,
          tint = iconTint,
          modifier = Modifier.size(14.dp),
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = contentColor,
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}

/**
 * Standardized compact top bar shared across primary modules of the app.
 */
@Composable
fun HomelyModuleTopBar(
  title: String,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  hubName: String? = null,
  onHubClick: (() -> Unit)? = null,
  hubTestTag: String? = null,
  subtitle: String? = null,
  onSearchClick: (() -> Unit)? = null,
  isSearchActive: Boolean = false,
  searchTestTag: String? = null,
  searchContentDescription: String = "Search",
  notificationCount: Int = 0,
  onNotificationsClick: (() -> Unit)? = null,
  notificationsTestTag: String? = null,
  notificationsContentDescription: String = "Alerts",
  onSyncClick: (() -> Unit)? = null,
  syncTestTag: String? = null,
  syncContentDescription: String = "Sync and Server Settings",
  pendingSyncCount: Int = 0,
  syncIcon: ImageVector = Icons.Rounded.Sync,
  syncPillLabel: String? = null,
  syncHealthy: Boolean = false,
  showBottomDivider: Boolean = false,
  extraActions: @Composable RowScope.() -> Unit = {},
  bottomContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
  // One slim row. The bottom bar already names the page, so the title is kept for screen readers only.
  Surface(
    color = MaterialTheme.colorScheme.background,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .padding(start = 12.dp, end = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(end = 6.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (!eyebrow.isNullOrBlank()) {
            Text(
              text = eyebrow,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (hubName.isNullOrBlank() && subtitle.isNullOrBlank()) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          } else {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .semantics {
                  heading()
                  text = AnnotatedString(title)
                },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (!hubName.isNullOrBlank()) {
                Surface(
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                  shape = RoundedCornerShape(999.dp),
                  modifier = Modifier
                    .then(
                      if (!subtitle.isNullOrBlank()) {
                        Modifier.widthIn(max = 138.dp)
                      } else {
                        Modifier.weight(1f, fill = false)
                      }
                    )
                    .clip(RoundedCornerShape(999.dp))
                    .then(if (hubTestTag != null) Modifier.testTag(hubTestTag) else Modifier)
                    .then(
                      if (onHubClick != null) {
                        Modifier.clickable(onClick = onHubClick)
                      } else {
                        Modifier
                      }
                    ),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.LocationOn,
                      contentDescription = "Active location",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(13.dp),
                    )
                    Text(
                      text = hubName,
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.primary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
              if (!subtitle.isNullOrBlank()) {
                Text(
                  text = subtitle,
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
        ) {
          extraActions()

          if (onSearchClick != null) {
            HomelyHeaderIconButton(
              icon = Icons.Rounded.Search,
              contentDescription = searchContentDescription,
              onClick = onSearchClick,
              containerColor = if (isSearchActive) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
              },
              tint = if (isSearchActive) {
                MaterialTheme.colorScheme.primary
              } else {
                MaterialTheme.colorScheme.onSurface
              },
              modifier = if (searchTestTag != null) Modifier.testTag(searchTestTag) else Modifier,
            )
          }

          if (onNotificationsClick != null) {
            HomelyHeaderIconButton(
              icon = Icons.Rounded.Notifications,
              contentDescription = notificationsContentDescription,
              onClick = onNotificationsClick,
              badgeCount = notificationCount,
              badgeColor = MaterialTheme.colorScheme.error,
              modifier = if (notificationsTestTag != null) Modifier.testTag(notificationsTestTag) else Modifier,
            )
          }

          if (onSyncClick != null) {
            if (syncPillLabel != null) {
              // Small icon only: green = synced, amber with a number = waiting to upload.
              val isAlert = pendingSyncCount > 0 || (!syncHealthy && syncPillLabel.contains("Offline", ignoreCase = true))
              HomelyHeaderIconButton(
                icon = syncIcon,
                contentDescription = syncContentDescription,
                onClick = onSyncClick,
                containerColor = when {
                  isAlert -> MaterialTheme.semanticColors.warningContainer
                  syncHealthy -> MaterialTheme.semanticColors.successContainer
                  else -> MaterialTheme.colorScheme.primaryContainer
                },
                tint = when {
                  isAlert -> MaterialTheme.semanticColors.warning
                  syncHealthy -> MaterialTheme.semanticColors.success
                  else -> MaterialTheme.colorScheme.primary
                },
                badgeCount = pendingSyncCount,
                badgeColor = MaterialTheme.semanticColors.warning,
                modifier = Modifier
                  .then(if (syncTestTag != null) Modifier.testTag(syncTestTag) else Modifier)
                  .semantics { text = AnnotatedString(syncPillLabel) },
              )
            } else {
              HomelyHeaderIconButton(
                icon = syncIcon,
                contentDescription = syncContentDescription,
                onClick = onSyncClick,
                containerColor = if (pendingSyncCount > 0) {
                  MaterialTheme.semanticColors.warningContainer
                } else {
                  MaterialTheme.colorScheme.primaryContainer
                },
                tint = if (pendingSyncCount > 0) {
                  MaterialTheme.semanticColors.warning
                } else {
                  MaterialTheme.colorScheme.primary
                },
                badgeCount = pendingSyncCount,
                badgeColor = MaterialTheme.semanticColors.warning,
                modifier = if (syncTestTag != null) Modifier.testTag(syncTestTag) else Modifier,
              )
            }
          }
        }
      }

      if (bottomContent != null) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          content = bottomContent,
        )
      }

      if (showBottomDivider) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      }
    }
  }
}

/**
 * Standardized compact sub-screen / push-screen top bar with icon badge,
 * back navigation, optional subtitle, actions slot, and hairline divider.
 */
@Composable
fun HomelyDetailTopBar(
  title: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  leadingIcon: ImageVector? = null,
  backTestTag: String? = null,
  backContentDescription: String = "Back",
  actions: @Composable RowScope.() -> Unit = {},
) {
  Surface(
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 0.dp,
    shadowElevation = 2.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 52.dp)
          .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .then(if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = backContentDescription,
          )
        }

        Row(
          modifier = Modifier
            .weight(1f)
            .padding(end = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (leadingIcon != null) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.size(30.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = leadingIcon,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(17.dp),
                )
              }
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
              Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
          content = actions,
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    }
  }
}

/**
 * Standardized FilterChip shared across all modules for unified height, borders, and contrast.
 */
@Composable
fun StandardFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
  selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
  selectedLabelColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    leadingIcon = leadingIcon?.let { icon ->
      {
        Icon(
          imageVector = icon,
          contentDescription = null,
          modifier = Modifier.size(15.dp),
        )
      }
    },
    colors = FilterChipDefaults.filterChipColors(
      selectedContainerColor = selectedContainerColor,
      selectedLabelColor = selectedLabelColor,
      selectedLeadingIconColor = selectedLabelColor,
      containerColor = MaterialTheme.colorScheme.surface,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    border = FilterChipDefaults.filterChipBorder(
      enabled = true,
      selected = selected,
      borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
      selectedBorderColor = selectedContainerColor,
    ),
    label = {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
      )
    },
    modifier = modifier.height(34.dp),
  )
}

/**
 * Standardized empty state card with tinted icon badge, crisp title, tip subtitle, and optional CTA.
 */
@Composable
fun StandardEmptyStateCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  actionLabel: String? = null,
  actionTestTag: String? = null,
  onActionClick: (() -> Unit)? = null,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
        shape = CircleShape,
        modifier = Modifier.size(52.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp),
          )
        }
      }
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (actionLabel != null && onActionClick != null) {
        Spacer(modifier = Modifier.height(4.dp))
        Button(
          onClick = onActionClick,
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier,
        ) {
          Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

/**
 * Search and filter area that stays at the top while a list scrolls.
 * All pages use it, so the side margins and gaps are the same everywhere.
 */
@Composable
fun HomelyStickyControls(content: @Composable ColumnScope.() -> Unit) {
  Surface(
    color = MaterialTheme.colorScheme.background,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      content = content,
    )
  }
}
