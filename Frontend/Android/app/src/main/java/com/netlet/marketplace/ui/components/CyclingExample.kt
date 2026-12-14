package com.netlet.marketplace.ui.components

import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.model.SearchExamples
import kotlinx.coroutines.delay

/**
 * The empty search field's words, the iPhone's `CyclingExample`: "Search for"
 * holds still and the example rolls up to the next every 2.6 seconds, inside
 * the line's own height so the field never jumps. Still with the phone's
 * animations off and under TalkBack, which reads the field's own words; with
 * no examples it says "Search NetLet".
 */
@Composable
fun CyclingExample(examples: List<String>, style: TextStyle, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    if (examples.isEmpty()) {
        Text(app.t("header.searchAria"), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
            (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true
    }
    var turn by remember(examples) { mutableIntStateOf(0) }
    LaunchedEffect(examples, still) {
        turn = 0
        if (examples.size < 2 || still) return@LaunchedEffect
        while (true) {
            delay(SearchExamples.STAY_MS)
            turn += 1
        }
    }
    // The sentence around the example, in the page's own order: the template split where the example goes.
    val parts = app.t("header.searchPlaceholder", "example" to "\u0001").split("\u0001")
    val before = parts.firstOrNull()?.trim().orEmpty()
    val after = parts.getOrNull(1)?.trim().orEmpty()
    // The words are for the eye: the field carries its own name for TalkBack, so a turning example is never read out.
    // The test tag, which no accessibility service reads, names the one showing for the screen tests.
    val showing = examples[turn % examples.size]
    Row(modifier.clearAndSetSemantics { testTag = "search-example:$showing" }, verticalAlignment = Alignment.CenterVertically) {
        if (before.isNotEmpty()) {
            Text(before, style = style, maxLines = 1)
            Spacer(Modifier.width(4.dp))
        }
        AnimatedContent(
            targetState = turn,
            transitionSpec = {
                (slideInVertically(spring(dampingRatio = 0.88f, stiffness = 300f)) { it } + fadeIn()) togetherWith
                    (slideOutVertically(spring(dampingRatio = 0.88f, stiffness = 300f)) { -it } + fadeOut())
            },
            modifier = Modifier.weight(1f, fill = false).clipToBounds(),
            label = "search-example",
        ) { shown ->
            Text(examples[shown % examples.size], style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (after.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(after, style = style, maxLines = 1)
        }
    }
}
