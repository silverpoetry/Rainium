package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.feature.search.EngineBadge
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.feature.search.SearchIcons
import silverpoetry.rainium.search.SearchScope
import androidx.core.graphics.drawable.toBitmap
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.R as Glyph
import silverpoetry.rainium.platform.HomeImages

private enum class Step(val title: String, val hint: String) {
    WELCOME("Rainium", ""),
    HOME("选择主页壁纸", "普通模式和无痕模式可以用不同的壁纸"),
    BROWSING("网页外观", ""),
    SEARCH("选择搜索引擎", ""),
    PRIVACY("隐私设置", "无痕模式不保存浏览和搜索记录"),
    EXTENSIONS("推荐扩展", "点“添加”前往商店，确认权限后再安装"),
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun SetupGuide(
    actions: BrowserActions, kind: ToolbarKind, initial: HomeLayout?, store: HomeImages?,
    saved: (HomeLayout) -> Unit, searchModel: SearchModel?, search: (() -> Unit)?,
    active: Boolean, close: () -> Unit, openStore: (String) -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val session = if (initial != null && store != null) remember(initial) { HomeEditSession(initial) } else null
    val commands = if (session != null && store != null) rememberHomeEditCommands(session, store, {
        saved(it)
        step = Step.BROWSING
    }, close) else null
    val busy = session?.busy == true
    val framing = session?.framing
    val colors = MaterialTheme.colorScheme
    val steps = Step.entries
    fun back() {
        when {
            busy -> Unit
            framing != null -> session.finishFraming(false)
            session?.sheet == HomeSheet.BING -> session.show(null)
            step != Step.WELCOME -> step = steps[step.ordinal - 1]
            else -> close()
        }
    }
    BackHandler(enabled = active) { back() }
    LaunchedEffect(active) {
        if (active) {
            withFrameNanos { }
            actions.introductionSeen()
        }
    }
    val welcome = step == Step.WELCOME
    val dark = colors.surface.luminance() < .4f
    val accent = if (dark) Color(0xFFA8E5FF) else Color(0xFF155DAD)
    fun next() {
        when {
            !active || busy -> Unit
            step == Step.HOME && commands != null && commands.session.draft != initial -> commands.save()
            step == Step.EXTENSIONS -> close()
            else -> step = steps[step.ordinal + 1]
        }
    }
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GuideBackdrop(welcome, dark)
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 570.dp)
                .fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!welcome) IconButton(::back, enabled = !busy && active) {
                        Icon(painterResource(Glyph.drawable.ic_back), "上一步", Modifier.size(24.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (step != Step.EXTENSIONS) TextButton(close, enabled = active && !busy) {
                        Text("跳过", color = colors.onSurface.copy(alpha = .8f))
                    }
                }
                AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), transitionSpec = {
                    val sign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(370)) { sign * it / 4 } + fadeIn(tween(250, 70)))
                        .togetherWith(slideOutHorizontally(tween(290)) { -sign * it / 4 } + fadeOut(tween(160)))
                }, label = "guide") { page ->
                    Column(Modifier.fillMaxSize().browserVerticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (page == Step.WELCOME) {
                            Welcome(dark)
                        } else {
                            Text(page.title, style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                            if (page.hint.isNotEmpty()) Text(page.hint, Modifier.padding(top = 9.dp),
                                textAlign = TextAlign.Center, color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(24.dp))
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                when (page) {
                                    Step.HOME -> if (session != null && store != null) {
                                        WallpaperPanel(session, store)
                                    } else ExtensionNote("主页加载后，可从右上角编辑壁纸。")
                                    Step.BROWSING -> WebStyleGuide(actions.options)
                                    Step.SEARCH -> SearchGuide(searchModel, search)
                                    Step.PRIVACY -> PrivacyGuide(actions)
                                    Step.EXTENSIONS -> {
                                        val manager = rememberExtensionManager(actions)
                                        ExtensionSuggestions(manager, openStore)
                                        manager.error?.let { ExtensionNote(it) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!welcome) {
                    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        for (page in steps.drop(1)) {
                            val width by androidx.compose.animation.core.animateDpAsState(
                                if (page == step) 21.dp else 7.dp, label = "position")
                            Spacer(Modifier.height(7.dp).width(width).background(
                                if (page == step) accent else accent.copy(alpha = .22f), CircleShape))
                        }
                    }
                }
                val shape = RoundedCornerShape(20.dp)
                val fill = if (!welcome) (if (dark) Color(0xFFA8E5FF) else Color(0xFF1660C4))
                    else if (dark) Color.White.copy(alpha = .14f) else Color.White.copy(alpha = .57f)
                Box(Modifier.widthIn(max = 376.dp).fillMaxWidth().padding(top = 8.dp, bottom = 24.dp)
                    .clip(shape).background(fill).border(1.dp, Color.White.copy(alpha = if (welcome) .72f else .15f), shape)
                    .clickable(enabled = active && !busy, role = Role.Button, onClick = ::next).heightIn(min = 57.dp),
                    contentAlignment = Alignment.Center) {
                    Text(when {
                        busy -> "正在处理…"
                        welcome -> "开始设置"
                        step == Step.EXTENSIONS -> "开始浏览"
                        step == Step.HOME && session != null && session.draft != initial -> "应用并继续"
                        else -> "继续"
                    }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        color = if (welcome) colors.onSurface else if (dark) Color(0xFF062C45) else Color.White)
                }
            }
        }
        if (session != null && store != null && step == Step.HOME) {
            if (session.sheet == HomeSheet.BING) HomeEditorOverlay(session, kind, store)
            if (framing != null) {
                val size = LocalWindowInfo.current.containerSize
                val picture = rememberWallpaper(store, framing,
                    WallpaperSize(size.width.coerceAtLeast(1), size.height.coerceAtLeast(1)).bucket(),
                    session.image(framing)).image
                Box(Modifier.fillMaxSize().background(colors.surface)) {
                    HomeScene(session, framing, picture, session.editingPrivate)
                    WallpaperPan(session, picture)
                    Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                        WallpaperControls(session, 64.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideBackdrop(welcome: Boolean, dark: Boolean) {
    val strength by androidx.compose.animation.core.animateFloatAsState(
        if (welcome) 1f else .15f, tween(470), label = "glass")
    val base = if (dark) Color(0xff111A26) else Color(0xffF5F9FF)
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(base)
        fun light(x: Float, y: Float, radius: Float, shade: Color) {
            drawRect(Brush.radialGradient(listOf(shade, shade.copy(alpha = 0f)), Offset(w * x, h * y),
                maxOf(w, h) * radius), alpha = (.24f + strength * .76f) * if (dark) .31f else .8f)
        }
        light(.95f, .05f, .62f, Color(0xff94BCD9))
        light(.0f, .15f, .48f, Color(0xffABDED1))
        light(.88f, .82f, .52f, Color(0xffFFE2BA))
        light(.1f, 1f, .54f, Color(0xff76C8D6))
        val shade = if (dark) .64f else 1f
        fun arc(path: Path, tint: Color, start: Offset, end: Offset) {
            drawPath(path, Brush.linearGradient(listOf(tint.copy(alpha = .49f), Color.White.copy(alpha = .22f),
                tint.copy(alpha = .03f), tint.copy(alpha = .35f)), start, end), alpha = strength * shade)
            drawPath(path, Brush.linearGradient(listOf(Color.White.copy(alpha = .15f), Color.White,
                Color(0xFFFBE4BD), tint), start, end), alpha = strength * .92f, style = Stroke(1.25.dp.toPx()))
        }
        arc(Path().apply {
            moveTo(-w * .25f, h * .12f)
            cubicTo(w * .25f, h * .51f, w * 1.05f, h * .24f, w * 1.16f, -h * .16f)
            lineTo(-w * .25f, -h * .16f)
            close()
        }, Color(0xff66B8AD), Offset(0f, h * .05f), Offset(w, h * .35f))
        arc(Path().apply {
            moveTo(-w * .18f, h * .46f)
            cubicTo(w * .08f, h * .71f, w * .67f, h * .84f, w * 1.22f, h * .5f)
            lineTo(w * 1.22f, h * 1.1f)
            lineTo(-w * .18f, h * 1.1f)
            close()
        }, Color(0xff559CDD), Offset(0f, h * .59f), Offset(w, h * .85f))
        arc(Path().apply {
            moveTo(-w * .15f, h * 1.14f)
            cubicTo(w * .59f, h * .67f, w * 1.07f, h * .83f, w * 1.1f, h * .28f)
            lineTo(w * 1.2f, h * 1.14f)
            close()
        }, Color(0xff42B6AC), Offset(w * .8f, h * .59f), Offset(w * .15f, h))
    }
}

@Composable
private fun Welcome(dark: Boolean) {
    val context = LocalContext.current
    val mark = remember(context) {
        val icon = context.packageManager.getApplicationIcon(context.applicationInfo)
        val shape = (icon as? android.graphics.drawable.AdaptiveIconDrawable)?.foreground ?: icon
        shape.toBitmap(384, 384).asImageBitmap()
    }
    Column(Modifier.padding(bottom = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(mark, null, Modifier.size(132.dp))
        Text("Rainium", fontSize = 49.sp, lineHeight = 58.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.6).sp,
            color = if (dark) Color.White else Color(0xff142F45))
        Text("欢迎使用", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium,
            letterSpacing = 3.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GuidePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = .87f))
        .padding(vertical = 6.dp), content = content)
}

@Composable
private fun ChoiceRow(labels: List<String>, index: Int, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        labels.forEachIndexed { i, label ->
            val selected = index == i
            val shape = RoundedCornerShape(17.dp)
            Box(Modifier.weight(1f).clip(shape).background(if (selected) colors.primary.copy(alpha = .12f)
                else colors.surfaceContainerLowest.copy(alpha = .9f))
                .border(1.dp, if (selected) colors.primary else Color.Transparent, shape)
                .selectable(selected, role = Role.RadioButton) { select(i) }.heightIn(min = 50.dp).padding(5.dp),
                contentAlignment = Alignment.Center) {
                Text(label, color = if (selected) colors.primary else colors.onSurface, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ColumnScope.WebStyleGuide(options: BrowserPreferences) {
    val night = options[Option.AUTO_DARK]
    val full = options[Option.WEB_TOP_UNDERLAY]
    val glassReady = silverpoetry.rainium.design.supportsGlass()
    val blur = options[Option.DOCK_BLUR]
    val liquid = glassReady && blur && options[Option.LIQUID_BAR]
    val paper by animateColorAsState(if (night) Color(0xff142332) else Color.White, label = "paper")
    val ink = if (night) Color.White else Color(0xff234264)
    Column(Modifier.widthIn(max = 334.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
        .clip(RoundedCornerShape(25.dp)).background(paper)) {
        val header = Brush.linearGradient(listOf(Color(0xff3D79AD), Color(0xff67BAAF)))
        Row(Modifier.fillMaxWidth().then(if (full) Modifier.background(header) else Modifier)
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("09:41", color = if (full) Color.White else ink, fontSize = 11.sp)
            Text("•••", color = if (full) Color.White else ink, fontSize = 11.sp)
        }
        Box(Modifier.fillMaxWidth().background(header).height(62.dp), contentAlignment = Alignment.Center) {
            Text("山间漫步", color = Color.White, letterSpacing = 4.sp, style = MaterialTheme.typography.titleLarge)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                repeat(5) { line ->
                    Spacer(Modifier.fillMaxWidth(if (line % 2 == 0) .89f else .64f)
                        .height(5.dp).background(ink.copy(alpha = .15f), CircleShape))
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.91f)
                .clip(CircleShape).background(Brush.horizontalGradient(when {
                    liquid -> listOf(Color(0xff74ABDC), Color(0xff65A7AC), Color(0xff9CB9D6))
                    blur -> listOf(lerp(paper, Color(0xff68B6BA), .28f), lerp(paper, Color(0xff6B99EC), .18f))
                    else -> listOf(paper, paper)
                }))
                .border(if (liquid) 1.5.dp else 1.dp, if (liquid) Color.White else ink.copy(alpha = .19f), CircleShape)
                .padding(horizontal = 13.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Glyph.drawable.ic_back), null, Modifier.size(16.dp), tint = ink)
                Text("rainium", color = ink, fontSize = 12.sp)
                Icon(painterResource(R.drawable.ic_menu), null, Modifier.size(16.dp), tint = ink)
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("系统开启深色模式时", style = MaterialTheme.typography.titleSmall)
        ChoiceRow(listOf("保留网页原色", "浅色网页转深色"), if (night) 1 else 0) { options.set(Option.AUTO_DARK, it == 1) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("工具栏背景", style = MaterialTheme.typography.titleSmall)
        val styles = if (glassReady) listOf("不模糊", "背景模糊", "液态玻璃") else listOf("不模糊", "背景模糊")
        ChoiceRow(styles, if (liquid) 2 else if (blur) 1 else 0) {
            options.set(Option.DOCK_BLUR, it != 0)
            if (glassReady) options.set(Option.LIQUID_BAR, it == 2)
        }
        if (liquid) Text("滑动地址栏时，背景会跟着手指折射。", style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
    }
    GuidePanel {
        SettingsToggle("网页顶栏沉浸", "让网页延伸到状态栏下方", full) { options.set(Option.WEB_TOP_UNDERLAY, it) }
    }
}

@Composable
private fun SearchGuide(model: SearchModel?, more: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    if (model != null) {
        val state by model.state.collectAsState()
        val catalog = state.catalog
        if (catalog != null) {
            val current = catalog.selected(SearchScope.GLOBAL)
            val choices = remember(catalog) {
                val list = catalog.engines.take(4)
                if (current in list) list else list.take(3) + current
            }
            SearchIcons(state.icons) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    choices.forEach { engine ->
                        val checked = current.id == engine.id
                        val shape = RoundedCornerShape(21.dp)
                        Row(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainerLowest.copy(alpha = .9f))
                            .border(1.5.dp, if (checked) colors.primary else Color.Transparent, shape)
                            .selectable(checked, enabled = !state.busy, role = Role.RadioButton) {
                                if (!checked) model.save(catalog.select(SearchScope.GLOBAL, engine.id))
                            }.padding(horizontal = 17.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            EngineBadge(engine)
                            Text(engine.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (checked) Icon(painterResource(R.drawable.ic_check), "已选择", Modifier.size(22.dp), colors.primary)
                        }
                    }
                }
            }
        }
        state.error?.let { Text(it, color = colors.error) }
        if (more != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(more) { Text("更多搜索设置") }
        }
    }
    GuidePanel { DefaultBrowserPreference(guide = true) }
}

@Composable
private fun PrivacyGuide(actions: BrowserActions) {
    val manager = rememberExtensionManager(actions)
    val options = actions.options
    var details by rememberSaveable { mutableStateOf(false) }
    GuidePanel {
        SettingsToggle("保存浏览历史", null, options[Option.SAVE_HISTORY]) { options.set(Option.SAVE_HISTORY, it) }
        SettingsToggle("保存搜索历史", null, options[Option.SAVE_SEARCH_HISTORY]) { options.set(Option.SAVE_SEARCH_HISTORY, it) }
    }
    GuidePanel {
        PrivateDefault(manager)
        manager.error?.let { ExtensionNote(it) }
        SettingLink("在无痕模式下显示", if (details) "收起" else "书签、历史和主页图标", R.drawable.ic_private_view) {
            details = !details
        }
        if (details) SettingsSwitches(SettingPage.DATA, actions.options)
    }
}
