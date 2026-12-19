package ro.latimp.app.agenda

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.TextBox
import ro.latimp.app.ui.LtSheet
import ro.latimp.core.ItemRules
import ro.latimp.core.Saved

/**
 * Foaia mașinii (`editCar`/`drawCar`/`saveCar`/`delCar`, q3a): numărul sau numele, „Salvează”, „Renunță” și, la editare, ștergerea în doi pași
 * (a doua atingere șterge mașina și toate termenele ei). [id] = null: mașină nouă. Scrie prin [onUpdate] (`AppState.update`); [onDone] primește mesajul de arătat după închidere.
 * shortcut: limita FREE_CARS („Planul gratuit are o singură mașină.”) rămâne deschisă, ca celelalte limite gratuite; etapa 6.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CarSheet(state: JsonObject, id: String?, onUpdate: ((JsonObject) -> JsonObject?) -> JsonObject?, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val car = id?.let { i -> (state["cars"] as? JsonArray)?.firstOrNull { (it as? JsonObject)?.str("id") == i } as? JsonObject }
    var name by remember { mutableStateOf(car?.str("n").orEmpty()) }
    var confirm by remember { mutableStateOf(false) } // `CE.del`: prima atingere cere confirmarea
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val count = if (id == null) 0 else ItemRules.carItems(state, id)
    val msgs = mapOf("Completează numărul sau numele" to stringResource(R.string.err_car_name), "Ai deja o mașină cu acest nume" to stringResource(R.string.err_car_dup))
    val saved = stringResource(R.string.car_saved); val deleted = stringResource(R.string.car_deleted)

    fun save() {
        when (val r = ItemRules.saveCar(state, id, name)) {
            is Saved.Err -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msgs[r.message] ?: r.message) }
            is Saved.Ok -> { if (onUpdate { cur -> (ItemRules.saveCar(cur, id, name) as? Saved.Ok)?.state } != null) onDone(saved); onDismiss() } // scrierea refuzată (null) nu spune „Salvat”
        }
    }
    fun delete() {
        if (!confirm) { confirm = true; return }
        if (onUpdate { cur -> ItemRules.delCar(cur, id!!).takeIf { it != cur } } != null) onDone(deleted); onDismiss()
    }

    LtSheet(onDismiss) {
        Box {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                Text(stringResource(if (id == null) R.string.car_new_title else R.string.car_edit_title), style = MaterialTheme.typography.headlineSmall)
                FieldLabel(stringResource(R.string.f_car_name))
                TextBox("car_name", name, { name = it }, stringResource(R.string.ph_car), max = 30)
                Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetButton(stringResource(R.string.btn_save), primary = true, onClick = ::save)
                    SheetButton(stringResource(R.string.btn_cancel), onClick = onDismiss)
                    if (id != null) SheetButton(
                        stringResource(when { !confirm -> R.string.car_delete; count == 0 -> R.string.car_delete_again; count == 1 -> R.string.car_delete_again_one; else -> R.string.car_delete_again_many }, count),
                        danger = true, onClick = ::delete,
                    )
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
        }
    }
}
