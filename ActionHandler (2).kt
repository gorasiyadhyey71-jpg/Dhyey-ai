package com.dhyey.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract

sealed class Action {
    data class OpenApp(val name: String) : Action()
    data class Dial(val number: String) : Action()
    data class Alarm(val hour: Int, val minute: Int) : Action()
    data class Search(val query: String) : Action()
    data class Navigate(val place: String) : Action()
    data class CallContact(val name: String) : Action()
    object Unknown : Action()
}

object ActionHandler {

    // Turns what the person said into an Action. Simple rules for now;
    // later this is where an AI model's reply can be mapped in.
    fun parse(text: String): Action {
        val t = text.lowercase().replace(".", "").trim()

        Regex("^open (.+)").find(t)?.let { return Action.OpenApp(it.groupValues[1].trim()) }

        Regex("^call ([\\d ]+)$").find(t)?.let {
            return Action.Dial(it.groupValues[1].replace(" ", ""))
        }

        Regex("^call (.+)").find(t)?.let { return Action.CallContact(it.groupValues[1].trim()) }

        Regex("alarm (?:for |at )?(\\d{1,2})(?:[: ](\\d{2}))? ?(am|pm)?").find(t)?.let {
            var hour = it.groupValues[1].toInt()
            val minute = it.groupValues[2].ifEmpty { "0" }.toInt()
            when (it.groupValues[3]) {
                "pm" -> if (hour < 12) hour += 12
                "am" -> if (hour == 12) hour = 0
            }
            if (hour in 0..23 && minute in 0..59) return Action.Alarm(hour, minute)
        }

        Regex("^(?:navigate to|directions to|take me to) (.+)").find(t)?.let {
            return Action.Navigate(it.groupValues[1].trim())
        }

        Regex("^(?:search for|search|google) (.+)").find(t)?.let {
            return Action.Search(it.groupValues[1].trim())
        }

        return Action.Unknown
    }

    // Runs the action and returns a sentence for the assistant to speak.
    fun run(context: Context, action: Action): String = try {
        when (action) {
            is Action.OpenApp -> openApp(context, action.name)

            // Opens the dialer with the number filled in. The person presses
            // the call button, so nothing is called without their confirmation.
            is Action.Dial -> {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.number}"))
                )
                "Opening the dialer. Press call to confirm."
            }

            is Action.Alarm -> {
                context.startActivity(
                    Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                )
                "Setting an alarm for %d:%02d.".format(action.hour, action.minute)
            }

            is Action.Search -> {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(action.query)))
                )
                "Searching for ${action.query}."
            }

            is Action.Navigate -> {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(action.place)))
                )
                "Getting directions to ${action.place}."
            }

            is Action.CallContact -> "Looking for ${action.name}."

            Action.Unknown -> "Sorry, I didn't understand that."
        }
    } catch (e: Exception) {
        "Sorry, I couldn't do that."
    }

    // Looks up a contact by name. Needs the READ_CONTACTS permission.
    fun findContact(context: Context, name: String): Pair<String, String>? = try {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"),
            null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }
    } catch (e: SecurityException) {
        null
    }

    // Places the call directly. Needs the CALL_PHONE permission.
    fun placeCall(context: Context, number: String, name: String): String = try {
        context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))))
        "Calling $name."
    } catch (e: SecurityException) {
        "I need phone permission to make calls."
    } catch (e: Exception) {
        "Sorry, I couldn't make that call."
    }

    private fun openApp(context: Context, name: String): String {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(launcher, 0)
            .firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) }
            ?: return "I couldn't find an app called $name."
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "I couldn't open $name."
        context.startActivity(intent)
        return "Opening ${match.loadLabel(pm)}."
    }
}
