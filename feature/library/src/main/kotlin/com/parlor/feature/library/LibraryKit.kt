package com.parlor.feature.library

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.parlor.core.design.GameIcon
import com.parlor.core.design.GameIconButton

/** Every menu screen opens with the same bar: a round back button, a title, and room for actions. */
@Composable
internal fun MenuHeader(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onBack != null) GameIconButton(GameIcon.BACK, stringResource(R.string.library_back), onBack, Modifier.testTag("menu-back"))
        // The name on the title screen shares its row with the star total and two buttons, so it
        // grows with the system font only as far as the row can bear.
        val scale = LocalDensity.current.fontScale
        val brand = MaterialTheme.typography.headlineMedium.let { it.copy(fontSize = it.fontSize * (minOf(scale, 1.15f) / scale)) }
        Text(title, style = if (onBack == null) brand else MaterialTheme.typography.titleLarge,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 2.dp).semantics { heading() })
        actions()
    }
}
