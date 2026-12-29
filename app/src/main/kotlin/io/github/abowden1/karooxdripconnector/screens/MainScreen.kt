package io.github.abowden1.karooxdripconnector.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.abowden1.karooxdripconnector.Limits
import io.github.abowden1.karooxdripconnector.R
import io.github.abowden1.karooxdripconnector.Units
import io.github.abowden1.karooxdripconnector.formatGlucose
import io.github.abowden1.karooxdripconnector.theme.AppTheme

@Composable
fun MainScreen(limits: Limits, units: Units, onChange: (Limits) -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            val unitName = stringResource(if (units == Units.MMOL) R.string.mmol else R.string.mgdl)
            Text(
                text = stringResource(R.string.range_title, unitName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            LimitRow(stringResource(R.string.low), formatGlucose(limits.low, units)) {
                onChange(limits.stepLow(it, units))
            }
            LimitRow(stringResource(R.string.high), formatGlucose(limits.high, units)) {
                onChange(limits.stepHigh(it, units))
            }
            Text(
                modifier = Modifier.padding(vertical = 12.dp),
                text = stringResource(R.string.about),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Button(modifier = Modifier.fillMaxWidth(), onClick = onClose) {
            Text(text = stringResource(id = R.string.close))
        }
    }
}

/** [onStep] gets -1 or 1 */
@Composable
private fun LimitRow(name: String, value: String, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(modifier = Modifier.weight(1f), text = name, color = MaterialTheme.colorScheme.onBackground)
        StepButton("−", stringResource(R.string.lower, name)) { onStep(-1) }
        Text(
            modifier = Modifier.width(60.dp),
            text = value,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        StepButton("+", stringResource(R.string.raise, name)) { onStep(1) }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    FilledTonalButton(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = description },
        contentPadding = PaddingValues(0.dp),
        onClick = onClick,
    ) {
        Text(text = symbol, style = MaterialTheme.typography.titleLarge)
    }
}

@Preview(
    widthDp = 256,
    heightDp = 426,
)
@Composable
fun DefaultPreview() {
    AppTheme {
        MainScreen(Limits(), Units.MGDL, onChange = {}, onClose = {})
    }
}
