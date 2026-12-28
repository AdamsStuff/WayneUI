package app.waynephone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.AppSearch
import app.waynephone.Findable

/** Search in the corner of All Apps: opens [FindAppScreen]. */
@Composable
internal fun SearchButton(onTap: () -> Unit) {
    Row(
        Modifier.height(72.dp).bigTap(RoundedCornerShape(20.dp), Palette.Card, border = Palette.CardBorder, onTap = onTap).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(28.dp))
        Text("Search", color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Type part of an app's name; the apps that match show underneath, above the keyboard. */
@Composable
fun FindAppScreen(onApp: (String) -> Unit) {
    val context = LocalContext.current
    val apps = remember {
        listOf(Findable(AppLauncher.ALARMS, listOf("Alarms and timer", "Clock"))) +
            // Texts go by "Text messages" here and by the app's own name elsewhere: either finds them.
            AppLauncher.installedApps(context).map { Findable(it.pkg, listOf(it.label, AppLauncher.label(context, it.pkg))) }
    }
    var typed by remember { mutableStateOf("") }
    val found = remember(typed) { AppSearch.find(apps, typed) }
    // New results start from their first page.
    val page = remember(typed) { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = { Text("App name", color = Palette.Muted, fontSize = 26.sp) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(30.dp)) },
            singleLine = true,
            textStyle = TextStyle(color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold),
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.CardBorder, cursorColor = Palette.Accent,
                focusedContainerColor = Palette.Card, unfocusedContainerColor = Palette.Card,
            ),
            // No autocorrect: it would "fix" app names.
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).focusRequester(focus),
        )
        when {
            typed.isBlank() -> Hint("Type the first few letters of the app's name.")
            found.isEmpty() -> Hint("No app has that name. Check the spelling, or try fewer letters.")
            else -> PagedApps(found, emptyList(), onApp, Modifier.weight(1f), page)
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, color = Palette.Soft, fontSize = 24.sp, lineHeight = 32.sp, modifier = Modifier.padding(horizontal = 6.dp))
