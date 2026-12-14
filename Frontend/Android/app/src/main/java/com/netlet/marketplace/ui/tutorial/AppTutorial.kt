package com.netlet.marketplace.ui.tutorial

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netlet.marketplace.app.AppModel
import com.netlet.marketplace.app.LocalApp
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.ui.Go
import com.netlet.marketplace.ui.SearchGlyph
import com.netlet.marketplace.ui.Tab
import com.netlet.marketplace.ui.components.CameraGlyph
import com.netlet.marketplace.ui.components.ChevronGlyph
import com.netlet.marketplace.ui.components.CountBadge
import com.netlet.marketplace.ui.components.MicGlyph
import com.netlet.marketplace.ui.components.TabIconImage
import com.netlet.marketplace.ui.components.assetBitmap
import com.netlet.marketplace.ui.theme.Brand
import com.netlet.marketplace.ui.theme.inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How many pages the tutorial has. */
const val TUTORIAL_PAGES = 5

/**
 * The tutorial a new install opens on, the iPhone's `AppTutorial` (on the
 * owner's word: "explain how to login or create account and use the app,
 * but make sure that there is a skip tutorial option"). Five pages a thumb
 * swipes or Next steps: what NetLet is; signing in or creating an account
 * (the switch, the email and the six-digit code); finding things (the search
 * field, typing, speaking or a photo, and the departments); adding to the
 * cart (the plus on a photo, the cart in the tab bar); and paying at the door
 * and following each parcel. Each page's picture is the shop's own controls
 * drawn small and acted out once as the page arrives.
 *
 * **Skip is on every page**, at the top with the language beside it, and
 * Back skips too. The last page ends where a new shopper wants to go:
 * Create account and Sign in open the Profile tab's form in that mode
 * (`AppModel.authModePreset`), Start shopping puts it away. However it ends
 * it is not shown again on its own; "How to use the app" under Help and
 * information opens it again. Less motion (animations off in the phone's
 * settings) draws every picture finished and the pages cut.
 */
@Composable
fun AppTutorial(go: Go, start: Int = 0) {
    val app = LocalApp.current
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val pager = rememberPagerState(initialPage = start.coerceIn(0, TUTORIAL_PAGES - 1)) { TUTORIAL_PAGES }
    val scope = rememberCoroutineScope()
    var days by remember { mutableIntStateOf(app.reference.rules.returnWindowDays) }
    LaunchedEffect(Unit) { runCatching { app.client.call(Api.returnPolicy) }.getOrNull()?.let { days = it.returnWindowDays } }

    fun finish(exit: AppModel.TutorialExit) {
        app.finishTutorial(exit)
        if (exit == AppModel.TutorialExit.REGISTER || exit == AppModel.TutorialExit.SIGN_IN) go.tab(Tab.PROFILE)
    }
    BackHandler { finish(AppModel.TutorialExit.SKIP) }
    val last = pager.currentPage == TUTORIAL_PAGES - 1

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Brand.tint, Brand.ground, Brand.ground)))
            // The tutorial is over the whole app: a press anywhere lands on it and nothing under it.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Brand.surface).border(1.dp, Brand.line, RoundedCornerShape(50))
                    .clickable { app.choose(app.language.other) }.padding(horizontal = 16.dp, vertical = 10.dp),
            ) { Text(app.t("header.language"), style = inter(14.sp, 600, Brand.navy)) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Brand.surface.copy(alpha = 0.92f)).border(1.dp, Brand.cardLine, RoundedCornerShape(50))
                    .semantics { onClick(label = app.t("ios.tutorial.skipHint")) { finish(AppModel.TutorialExit.SKIP); true } }
                    .clickable { finish(AppModel.TutorialExit.SKIP) }.padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text(app.t("ios.tutorial.skip"), style = inter(15.sp, 700, Brand.navy)) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { index ->
            TutorialPage(index, active = pager.currentPage == index, still = still, days = days)
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 20.dp)
                .clearAndSetSemantics { contentDescription = app.t("ios.tutorial.progress", "current" to pager.currentPage + 1, "total" to TUTORIAL_PAGES) },
            horizontalArrangement = Arrangement.Center,
        ) {
            for (index in 0 until TUTORIAL_PAGES) {
                val on = index == pager.currentPage
                val width by animateDpAsState(if (on) 24.dp else 8.dp, if (still) tween(0) else spring(dampingRatio = 0.8f), label = "dot")
                Box(Modifier.padding(horizontal = 3.dp).width(width).height(8.dp).clip(RoundedCornerShape(50)).background(if (on) Brand.navyFill else Brand.line))
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!last) {
                Filled(app.t("ios.tutorial.next"), arrow = true) {
                    // One past where the pager is heading, so a press while it slides still moves on.
                    val next = (pager.targetPage + 1).coerceAtMost(TUTORIAL_PAGES - 1)
                    scope.launch { if (still) pager.scrollToPage(next) else pager.animateScrollToPage(next) }
                }
            } else if (app.session.user != null) {
                Filled(app.t("ios.tutorial.startShopping")) { finish(AppModel.TutorialExit.SHOP) }
            } else {
                Filled(app.t("auth.modeRegister")) { finish(AppModel.TutorialExit.REGISTER) }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                        .border(1.dp, Brand.navy.copy(alpha = 0.25f), RoundedCornerShape(50)).clickable { finish(AppModel.TutorialExit.SIGN_IN) },
                    contentAlignment = Alignment.Center,
                ) { Text(app.t("header.signIn"), style = inter(16.sp, 700, Brand.navy)) }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(50)).clickable { finish(AppModel.TutorialExit.SHOP) },
                    contentAlignment = Alignment.Center,
                ) { Text(app.t("ios.tutorial.startShopping"), style = inter(15.sp, 700, Brand.accentInk)) }
            }
        }
    }
}

/** The tutorial's main button: navy, the page's width, a capsule. */
@Composable
private fun Filled(label: String, arrow: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(50)).background(Brand.navyFill).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = inter(16.sp, 700, Color.White))
        if (arrow) {
            Spacer(Modifier.width(8.dp))
            ChevronGlyph(12.dp, Color.White)
        }
    }
}

/** One page: its picture, its title and what it says, rising into place the first time it is the one showing. */
@Composable
private fun TutorialPage(index: Int, active: Boolean, still: Boolean, days: Int) {
    val app = LocalApp.current
    // The page showing as the tutorial opens is drawn at once; the others rise in as they arrive.
    var shown by remember { mutableStateOf(active) }
    LaunchedEffect(active) { if (active) shown = true }
    val up = shown || still
    val rise by animateFloatAsState(if (up) 1f else 0f, if (still) tween(0) else spring(dampingRatio = 0.8f, stiffness = 300f), label = "rise")
    val title = when (index) {
        0 -> app.t("ios.tutorial.welcomeTitle")
        1 -> app.t("ios.tutorial.accountTitle")
        2 -> app.t("ios.tutorial.findTitle")
        3 -> app.t("ios.tutorial.cartTitle")
        else -> app.t("ios.tutorial.ordersTitle")
    }
    val words = when (index) {
        0 -> app.t("ios.tutorial.welcomeBody")
        1 -> app.t("ios.tutorial.accountBody", "profile" to app.t("nav.profile"), "create" to app.t("auth.modeRegister"))
        2 -> app.t("ios.tutorial.findBody", "categories" to app.t("nav.categories"))
        3 -> app.t("ios.tutorial.cartBody", "cart" to app.t("nav.cart"))
        else -> app.t("ios.tutorial.ordersBody", "profile" to app.t("nav.profile"), "orders" to app.t("account.myOrders"), "days" to days)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pictureHeight = (maxHeight * 0.5f).coerceIn(200.dp, 300.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.widthIn(max = 380.dp).fillMaxWidth().height(pictureHeight).alpha(rise).scale(0.92f + 0.08f * rise)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                when (index) {
                    0 -> WelcomePicture(active, still)
                    1 -> AccountPicture(active, still)
                    2 -> FindPicture(active, still)
                    3 -> CartPicture(active, still)
                    else -> OrdersPicture(active, still)
                }
            }
            Column(
                Modifier.padding(start = 28.dp, end = 28.dp, top = 28.dp).alpha(rise).offset(y = (16 * (1 - rise)).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = inter(26.sp, 800, Brand.navy), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(words, style = inter(16.sp, 400, Brand.body).copy(lineHeight = 23.sp), textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * Plays a picture's little scene once each time its page arrives: `steps`
 * moments, `gap` milliseconds apart, after a short wait. With less motion
 * the scene is drawn finished.
 */
@Composable
private fun scene(active: Boolean, still: Boolean, steps: Int, gap: Long = 450, wait: Long = 350): Int {
    var moment by remember { mutableIntStateOf(if (still) steps else 0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        if (still) { moment = steps; return@LaunchedEffect }
        moment = 0
        delay(wait)
        for (step in 1..steps) {
            moment = step
            delay(gap)
        }
    }
    return moment
}

/** A white card the pictures are drawn on, the shop's own panel. */
@Composable
private fun PictureCard(content: @Composable () -> Unit) {
    Box(
        Modifier.padding(horizontal = 24.dp).fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = Brand.shadow.copy(alpha = 0.12f), spotColor = Brand.shadow.copy(alpha = 0.12f))
            .background(Brand.surface, RoundedCornerShape(28.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(28.dp)).padding(18.dp),
    ) { content() }
}

/** NetLet's street with the logo on it, and three of the departments' pictures floating gently round it. */
@Composable
private fun WelcomePicture(active: Boolean, still: Boolean) {
    val app = LocalApp.current
    val street = assetBitmap(app.reference.assets.heroSlides.firstOrNull { "street" in it } ?: app.reference.assets.heroSlides.firstOrNull())
    val logo = assetBitmap(app.reference.assets.logo)
    val float = rememberInfiniteTransition(label = "float")
    val drift by float.animateFloat(-6f, 6f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "drift")
    val lift = if (still || !active) 0f else drift
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.padding(horizontal = 40.dp).fillMaxWidth().height(200.dp)
                .shadow(16.dp, RoundedCornerShape(28.dp), ambientColor = Brand.shadow.copy(alpha = 0.14f), spotColor = Brand.shadow.copy(alpha = 0.14f))
                .clip(RoundedCornerShape(28.dp)).background(Brand.navyFill),
        ) {
            street?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Brand.navy.copy(alpha = 0.55f)))))
            logo?.let {
                Box(Modifier.align(Alignment.BottomStart).padding(14.dp).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.width(96.dp).height(30.dp))
                }
            }
        }
        Floating("electronics", (-130).dp, (-100).dp, lift)
        Floating("beauty", 135.dp, (-74).dp, -lift)
        Floating("home-and-kitchen", 122.dp, 104.dp, lift)
    }
}

@Composable
private fun Floating(slug: String, x: Dp, y: Dp, lift: Float) {
    val app = LocalApp.current
    val art = assetBitmap(app.reference.departmentArt(slug))
    Box(
        Modifier.offset(x = x, y = y + lift.dp).size(74.dp)
            .shadow(10.dp, RoundedCornerShape(20.dp), ambientColor = Brand.shadow.copy(alpha = 0.12f), spotColor = Brand.shadow.copy(alpha = 0.12f))
            .background(Brand.surface, RoundedCornerShape(20.dp)).padding(8.dp),
    ) { art?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) } }
}

/** The sign-in form drawn small: the switch slides to Create account, the email is there, and the six-digit code fills in box by box, then a tick. */
@Composable
private fun AccountPicture(active: Boolean, still: Boolean) {
    val app = LocalApp.current
    val code = listOf("4", "8", "2", "9", "1", "6")
    val moment = scene(active, still, steps = code.size + 2, gap = 220)
    PictureCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.of(0xFFEEF0F4, 0xFF222835)).padding(4.dp)) {
                Half(app.t("header.signIn"), on = moment < 1)
                Half(app.t("auth.modeRegister"), on = moment >= 1)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.t("auth.email"), style = inter(12.sp, 600, Brand.muted))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxWidth().height(42.dp).border(1.dp, Brand.line, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                        Text("you@example.com", style = inter(15.sp, 500, Brand.ink))
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((index, digit) in code.withIndex()) {
                            val filled = moment >= index + 2
                            val grow by animateFloatAsState(if (filled) 1f else 0.94f, if (still) tween(0) else spring(dampingRatio = 0.6f), label = "box")
                            Box(
                                Modifier.weight(1f).height(46.dp).scale(grow).clip(RoundedCornerShape(10.dp))
                                    .background(if (filled) Brand.tint else Brand.surface)
                                    .border(if (filled) 1.5.dp else 1.dp, if (filled) Brand.navy else Brand.line, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) { if (filled) Text(digit, style = inter(20.sp, 800, Brand.navy)) }
                        }
                    }
                    val done = moment >= code.size + 2
                    val pop by animateFloatAsState(if (done) 1f else 0.2f, if (still) tween(0) else spring(dampingRatio = 0.55f), label = "tick")
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-14).dp).size(28.dp).scale(pop).alpha(if (done) 1f else 0f)
                            .background(Brand.surface, CircleShape).padding(2.dp).background(Brand.successSolid, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("✓", style = inter(15.sp, 800, Color.White)) }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Half(title: String, on: Boolean) {
    Box(
        Modifier.weight(1f).heightIn(min = 36.dp).clip(RoundedCornerShape(11.dp)).background(if (on) Brand.surface else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) { Text(title, style = inter(13.5.sp, if (on) 700 else 600, if (on) Brand.navy else Brand.muted), maxLines = 1) }
}

/** The search field typing a department's name, a microphone and a camera beside it, and the departments' pictures popping in under it. */
@Composable
private fun FindPicture(active: Boolean, still: Boolean) {
    val app = LocalApp.current
    val departments = app.reference.shopDepartments.take(3)
    val word = departments.firstOrNull()?.let { app.t(it.label) }.orEmpty()
    val moment = scene(active, still, steps = word.length + 4, gap = 120)
    PictureCard {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Brand.surface)
                    .border(if (moment > 0) 1.5.dp else 1.dp, if (moment > 0) Brand.navy else Brand.line, RoundedCornerShape(50))
                    .padding(start = 14.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SearchGlyph(Brand.muted)
                Text(word.take(moment.coerceAtMost(word.length)), style = inter(16.sp, 500, Brand.ink), maxLines = 1)
                if (moment <= word.length) Box(Modifier.width(2.dp).height(20.dp).background(Brand.navy))
                Spacer(Modifier.weight(1f))
                MicGlyph(18.dp)
                CameraGlyph(18.dp)
                Box(Modifier.size(36.dp).background(Brand.navyFill, CircleShape), contentAlignment = Alignment.Center) { SearchGlyph(Color.White) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((index, department) in departments.withIndex()) {
                    val shown = moment > word.length + index
                    val pop by animateFloatAsState(if (shown) 1f else 0.6f, if (still) tween(0) else spring(dampingRatio = 0.6f), label = "tile")
                    val art = assetBitmap(app.reference.departmentArt(department.slug))
                    Column(Modifier.weight(1f).scale(pop).alpha(if (shown) 1f else 0f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(Brand.tileField).padding(6.dp)) {
                            art?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                        }
                        Text(app.t(department.label), style = inter(11.5.sp, 600, Brand.navy), maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** A product card: a finger presses the plus on its photo, the plus becomes the count, and the cart's badge in the tab bar hops in. */
@Composable
private fun CartPicture(active: Boolean, still: Boolean) {
    val app = LocalApp.current
    val moment = scene(active, still, steps = 3, gap = 550, wait = 500)
    val art = assetBitmap(app.reference.departmentArt("electronics"))
    Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(
            Modifier.widthIn(max = 220.dp).weight(1f)
                .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = Brand.shadow.copy(alpha = 0.1f), spotColor = Brand.shadow.copy(alpha = 0.1f))
                .background(Brand.surface, RoundedCornerShape(24.dp)).border(1.dp, Brand.cardLine, RoundedCornerShape(24.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp)).background(Brand.tileField)) {
                art?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp)) }
                Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                    if (moment >= 2) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                Modifier.height(36.dp).background(Brand.navyFill, RoundedCornerShape(50)).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("−", style = inter(15.sp, 700, Color.White))
                                Text("1", style = inter(15.sp, 800, Color.White))
                                Text("+", style = inter(15.sp, 700, Color.White))
                            }
                        }
                    } else {
                        val press by animateFloatAsState(if (moment == 1) 0.9f else 1f, if (still) tween(0) else spring(dampingRatio = 0.6f), label = "press")
                        Box(
                            Modifier.size(36.dp).scale(press).shadow(4.dp, CircleShape).background(Brand.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text("+", style = inter(20.sp, 700, Brand.navy)) }
                    }
                }
            }
            Box(Modifier.width(120.dp).height(10.dp).background(Brand.line, RoundedCornerShape(50)))
            Box(Modifier.width(80.dp).height(10.dp).background(Brand.line.copy(alpha = 0.6f), RoundedCornerShape(50)))
            Box(Modifier.width(70.dp).height(12.dp).background(Brand.navy.copy(alpha = 0.85f), RoundedCornerShape(50)))
        }
        // The tab bar's cart, as the bar draws it, its badge hopping in once the plus is pressed.
        val icons = app.reference.tabIcons
        val counted = moment >= 3
        val hop by animateFloatAsState(if (counted) 1f else 0.3f, if (still) tween(0) else spring(dampingRatio = 0.5f), label = "badge")
        Box(
            Modifier.shadow(10.dp, RoundedCornerShape(50), ambientColor = Brand.shadow.copy(alpha = 0.1f), spotColor = Brand.shadow.copy(alpha = 0.1f))
                .background(Brand.surface, RoundedCornerShape(50)).padding(5.dp)
                .background(if (counted) Brand.tabPill else Brand.surface, RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            icons.icons["cart"]?.let { TabIconImage(it, filled = counted, tint = Brand.navy, defaultStroke = icons.strokeWidth, defaultSize = icons.size) }
            if (counted) CountBadge(1, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-8).dp).scale(hop))
        }
    }
}

/** Cash at the door, and a parcel's four steps filling one after another. */
@Composable
private fun OrdersPicture(active: Boolean, still: Boolean) {
    val app = LocalApp.current
    val steps = listOf("track.placed", "track.preparing", "track.onTheWay", "track.delivered")
    val moment = scene(active, still, steps = 3, gap = 600, wait = 400)
    PictureCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                Modifier.height(34.dp).background(Brand.successFill, RoundedCornerShape(50)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.width(18.dp).height(12.dp).border(1.5.dp, Brand.success, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(4.dp).background(Brand.success, CircleShape))
                }
                Text(app.t("checkout.payCod"), style = inter(13.5.sp, 700, Brand.success))
            }
            Column {
                for ((index, key) in steps.withIndex()) {
                    val done = moment > index
                    val bump by animateFloatAsState(if (moment == index + 1) 1.1f else 1f, if (still) tween(0) else spring(dampingRatio = 0.6f), label = "step")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(34.dp).scale(bump).background(if (done) Brand.navyFill else Brand.well, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (done) "✓" else "${index + 1}", style = inter(14.sp, 700, if (done) Color.White else Brand.muted)) }
                        Text(app.t(key), style = inter(14.5.sp, if (done) 700 else 500, if (done) Brand.navy else Brand.muted))
                    }
                    if (index < steps.size - 1) {
                        Box(Modifier.padding(start = 15.5.dp).width(3.dp).height(14.dp).background(if (moment > index + 1) Brand.navyFill else Brand.line, RoundedCornerShape(50)))
                    }
                }
            }
        }
    }
}
