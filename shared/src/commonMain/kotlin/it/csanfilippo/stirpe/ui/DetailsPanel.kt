package it.csanfilippo.stirpe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** The details of the selected individual, with links to their relatives. */
@Composable
internal fun DetailsPanel(state: StirpeState, document: Document, modifier: Modifier = Modifier) {
    val selected = state.selected
    val details = remember(document, selected) { selected?.let { IndividualDetails.of(document.tree, it) } }
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        if (details == null) {
            Text(
                "Click a card to see who it is and how they are related.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(details.name, style = MaterialTheme.typography.titleLarge)
        Text(details.sex, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.focus != selected) {
            OutlinedButton(onClick = { state.focusOn(selected!!) }, modifier = Modifier.padding(top = 10.dp)) {
                Text("Focus the chart here")
            }
        }
        Spacer(Modifier.height(8.dp))
        for ((what, text) in details.facts) Fact(what, text)
        details.note?.let { note ->
            Spacer(Modifier.height(8.dp))
            Text(note, style = MaterialTheme.typography.bodySmall)
        }

        for (parents in details.parents) {
            Heading(parents.title)
            if (parents.parents.isEmpty()) Unknown()
            for (parent in parents.parents) RelativeLink(parent, state)
        }
        for (family in details.families) {
            Heading("Family")
            family.spouse?.let { RelativeLink(it, state) } ?: Unknown("Partner unknown")
            for ((what, text) in family.events) Fact(what, text)
            if (family.children.isNotEmpty()) {
                Text(
                    "Children",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                )
                for (child in family.children) RelativeLink(child, state, Modifier.padding(start = 12.dp))
            }
        }
        if (details.siblings.isNotEmpty()) {
            Heading("Siblings")
            for (sibling in details.siblings) RelativeLink(sibling, state)
        }
        if (details.halfSiblings.isNotEmpty()) {
            Heading("Half-siblings")
            for (sibling in details.halfSiblings) RelativeLink(sibling, state)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
    )
}

@Composable
private fun Fact(what: String, text: String) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(76.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Unknown(text: String = "Unknown") {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A relative's name and years; a click selects them and brings their card into view. */
@Composable
private fun RelativeLink(relative: Relative, state: StirpeState, modifier: Modifier = Modifier) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(relative.name) }
            if (relative.lifeSpan.isNotEmpty()) withStyle(SpanStyle(color = secondary)) { append("  ${relative.lifeSpan}") }
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .fillMaxWidth()
            .clickable { state.show(relative.xref) }
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(vertical = 3.dp),
    )
}
