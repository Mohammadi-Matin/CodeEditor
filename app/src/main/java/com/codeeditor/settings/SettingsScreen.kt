package com.codeeditor.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.app.MainViewModel
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.core.designsystem.editorFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, settings: AppSettings, modifier: Modifier = Modifier) {
    val colors = Ui.colors
    Column(modifier.fillMaxSize().background(colors.sidebar)) {
        Row(Modifier.fillMaxWidth().height(46.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SETTINGS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.secondaryText)
        }
        HorizontalDivider(color = colors.divider)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {

            SectionTitle("Appearance")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in ThemeMode.values()) {
                    FilterChip(
                        selected = settings.theme == m,
                        onClick = { vm.updateSetting(SettingsKeys.THEME, m.name) },
                        label = { Text(m.label) }
                    )
                }
            }

            SectionTitle("Editor font")
            var sliderValue by remember(settings.fontSize) { mutableFloatStateOf(settings.fontSize.toFloat()) }
            Text("Size: ${sliderValue.toInt()} sp", fontSize = 13.sp, color = colors.text)
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { vm.updateSetting(SettingsKeys.FONT_SIZE, sliderValue.toInt()) },
                valueRange = 10f..28f,
                steps = 17
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in EditorFont.values()) {
                    FilterChip(
                        selected = settings.font == f,
                        onClick = { vm.updateSetting(SettingsKeys.FONT, f.name) },
                        label = { Text(f.label) }
                    )
                }
            }
            Text(
                "int main(void) { return 0; }",
                style = TextStyle(
                    fontFamily = editorFontFamily(settings.font),
                    fontSize = sliderValue.toInt().sp,
                    color = colors.text
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.editorBackground, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            )

            SectionTitle("Indentation")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in listOf(2, 4, 8)) {
                    FilterChip(
                        selected = settings.tabSize == n,
                        onClick = { vm.updateSetting(SettingsKeys.TAB_SIZE, n) },
                        label = { Text("$n spaces") }
                    )
                }
            }
            SwitchRow("Auto indentation", "Keep indentation on new lines", settings.autoIndent) {
                vm.updateSetting(SettingsKeys.AUTO_INDENT, it)
            }
            SwitchRow("Auto-close brackets and quotes", null, settings.autoClose) {
                vm.updateSetting(SettingsKeys.AUTO_CLOSE, it)
            }

            SectionTitle("Display")
            SwitchRow("Word wrap", null, settings.wordWrap) { vm.updateSetting(SettingsKeys.WORD_WRAP, it) }
            SwitchRow("Line numbers", null, settings.lineNumbers) { vm.updateSetting(SettingsKeys.LINE_NUMBERS, it) }
            SwitchRow("Syntax highlighting", "Turned off automatically for files over 150,000 characters", settings.syntaxHighlight) {
                vm.updateSetting(SettingsKeys.SYNTAX, it)
            }

            SectionTitle("Files")
            Text("Default save location", fontSize = 14.sp, color = colors.text)
            Text(
                if (settings.defaultSaveLocation.isEmpty()) "Not set — Save As asks every time"
                else settings.defaultSaveLocationName.ifEmpty { "Selected folder" },
                fontSize = 12.sp,
                color = colors.secondaryText
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.requestPickDefaultLocation() }) { Text("Choose folder") }
                if (settings.defaultSaveLocation.isNotEmpty()) {
                    TextButton(onClick = { vm.clearDefaultLocation() }) { Text("Clear") }
                }
            }

            SectionTitle("About")
            Text(
                "Code Editor 0.1.0 · Phase 1: editor, files and settings.\n" +
                    "Runtime options (Python, C/C++, Jupyter) will appear here when those backends are added.",
                fontSize = 12.sp,
                color = colors.secondaryText
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val colors = Ui.colors
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.accent,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = Ui.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, color = colors.text)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = colors.secondaryText)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
