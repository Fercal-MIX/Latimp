package ro.latimp.app.ui

import android.content.Context
import android.provider.Settings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `moOK()` (q8h) negat: animații oprite din sistem (scara 0) sau din setările aplicației (`ui.motion == "off"`). */
fun reduceMotion(state: JsonObject, ctx: Context): Boolean =
    Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
        ((state["ui"] as? JsonObject)?.get("motion") as? JsonPrimitive)?.content == "off"
