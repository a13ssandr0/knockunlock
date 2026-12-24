package io.github.a13ssandr0.knockunlock.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.a13ssandr0.knockunlock.R
import io.github.a13ssandr0.knockunlock.net.Phase

/**
 * A door as a tile, with the colours and icons of the home screen widget. It opens only on a long press, so
 * that a stray tap while the app is unlocked cannot open a door; [onClick] only explains that.
 * [phase] null = at rest.
 */
@Composable
fun DoorTile(name: String, phase: Phase?, onClick: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (phase) {
        null -> colors.primaryContainer to colors.onPrimaryContainer
        is Phase.Connecting, Phase.Authenticating -> colors.secondaryContainer to colors.onSecondaryContainer
        Phase.Unlocked -> colors.primary to colors.onPrimary
        is Phase.Failed -> colors.errorContainer to colors.onErrorContainer
    }
    val status = when (phase) {
        null -> null
        is Phase.Connecting -> R.string.widget_connecting
        Phase.Authenticating -> R.string.widget_auth
        Phase.Unlocked -> R.string.widget_unlocked
        is Phase.Failed -> when (phase.kind) {
            Phase.Kind.UNREACHABLE -> R.string.widget_unreachable
            Phase.Kind.CREDENTIALS -> R.string.widget_credentials
            Phase.Kind.OTHER -> R.string.widget_error
        }
    }
    val icon = when (phase) {
        null -> R.drawable.ic_unlock_00
        is Phase.Connecting, Phase.Authenticating -> null // spinner
        Phase.Unlocked -> R.drawable.ic_lock_open
        is Phase.Failed -> when (phase.kind) {
            Phase.Kind.UNREACHABLE -> R.drawable.ic_mobiledata_off
            Phase.Kind.CREDENTIALS -> R.drawable.ic_key_off
            Phase.Kind.OTHER -> R.drawable.ic_error
        }
    }
    val shape = RoundedCornerShape(20.dp)
    Surface(
        color = background,
        contentColor = foreground,
        shape = shape,
        modifier = modifier.heightIn(min = 80.dp).clip(shape).combinedClickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.door_hold_hint),
            onLongClickLabel = stringResource(R.string.action_open),
            onLongClick = onOpen,
            onClick = onClick,
        ),
    ) {
        Column(
            Modifier.padding(6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Fixed slot, so the text does not move when the state changes.
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (icon == null) CircularProgressIndicator(Modifier.size(20.dp), color = foreground, strokeWidth = 2.dp)
                else Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp))
            }
            Text(
                name,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (status != null) {
                Text(stringResource(status), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            }
        }
    }
}
