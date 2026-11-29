package com.masselli.tvremote

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var tvIp: EditText
    private lateinit var rokuIp: EditText
    private lateinit var rokuHdmi: EditText
    private lateinit var channels: EditText
    private lateinit var speak: CheckBox
    private lateinit var autoTune: CheckBox
    private lateinit var muteForCommand: CheckBox
    private lateinit var sdUser: EditText
    private lateinit var sdPass: EditText
    private lateinit var sdZip: EditText
    private lateinit var hidden: EditText
    private lateinit var onlyMine: CheckBox
    private lateinit var searchKeys: EditText
    private lateinit var status: TextView

    private val navy = Color.parseColor("#1E3A5F")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(buildUi())
    }

    /** Set after pasting settings, so the old values on screen aren't saved over them. */
    private var skipSave = false

    override fun onPause() {
        if (!skipSave) save()
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun save() {
        if (tvIp.text.toString().trim() != prefs.samsungIp) prefs.samsungToken = ""
        prefs.samsungIp = tvIp.text.toString()
        prefs.rokuIp = rokuIp.text.toString()
        prefs.rokuHdmi = rokuHdmi.text.toString()
        prefs.channelsText = channels.text.toString()
        prefs.speak = speak.isChecked
        prefs.autoTune = autoTune.isChecked
        prefs.muteForCommand = muteForCommand.isChecked
        val user = sdUser.text.toString().trim()
        if (user != prefs.sdUser) { prefs.sdToken = ""; prefs.sdLineup = "" }
        prefs.sdUser = user
        val pass = sdPass.text.toString()
        if (pass.isNotEmpty()) {
            prefs.sdPasswordHash = SchedulesDirect.sha1(pass)
            prefs.sdToken = ""
            sdPass.setText("")
            sdPass.hint = "saved (type again only to change it)"
        }
        if (sdZip.text.toString().trim() != prefs.sdZip) prefs.sdLineup = ""
        prefs.sdZip = sdZip.text.toString()
        prefs.hiddenChannels = hidden.text.toString()
        prefs.onlyMyChannels = onlyMine.isChecked
        prefs.samsungSearchKeys = searchKeys.text.toString().ifBlank { Prefs.DEFAULT_SEARCH_KEYS }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun label(text: String, sp: Float = 18f, bold: Boolean = true) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(if (bold) navy else Color.DKGRAY)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(14), 0, dp(4))
    }

    private fun field(value: String, hint: String, numeric: Boolean = false) = EditText(this).apply {
        setText(value)
        this.hint = hint
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setSingleLine()
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setOnClickListener { onClick() }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(40))
        }
        root.addView(TextView(this).apply {
            text = "Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(navy)
        })

        status = label("", 18f, bold = false)

        root.addView(button("🔍  Find my TV and Roku on the Wi-Fi") { findDevices() })
        root.addView(status)

        root.addView(label("Samsung TV address"))
        tvIp = field(prefs.samsungIp, "e.g. 192.168.1.50"); root.addView(tvIp)
        root.addView(button("Pair with the TV (watch the TV for an Allow box)") { pairTv() })

        root.addView(label("Roku address"))
        rokuIp = field(prefs.rokuIp, "e.g. 192.168.1.60"); root.addView(rokuIp)
        root.addView(button("Test the Roku") { testRoku() })

        root.addView(label("Which HDMI port is the Roku plugged into? (1, 2, 3 or 4)"))
        root.addView(label("Leave blank to let the Roku switch the TV itself (needs Anynet+ turned on in the TV's settings).", 15f, bold = false))
        rokuHdmi = field(prefs.rokuHdmi, "blank, or 1-4", numeric = true); root.addView(rokuHdmi)

        root.addView(label("Buttons that open Samsung's search screen"))
        root.addView(label("The app presses these to get to Search, then types what you asked for. Use remote button names separated by commas; *3 repeats a button 3 times; wait pauses a second. Example: HOME, wait, LEFT*12, RIGHT*2, ENTER", 15f, bold = false))
        searchKeys = field(prefs.samsungSearchKeys, Prefs.DEFAULT_SEARCH_KEYS); root.addView(searchKeys)
        root.addView(button("Test Samsung search (looks for NCIS)") { testSamsungSearch() })
        root.addView(button("Reset search buttons to the default") { searchKeys.setText(Prefs.DEFAULT_SEARCH_KEYS) })

        speak = CheckBox(this).apply {
            text = "Speak replies out loud"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isChecked = prefs.speak
        }
        root.addView(speak)
        autoTune = CheckBox(this).apply {
            text = "When a show I ask for is on now, switch to it without asking"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isChecked = prefs.autoTune
        }
        root.addView(autoTune)
        muteForCommand = CheckBox(this).apply {
            text = "Hands-free: mute the TV while I say a command"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isChecked = prefs.muteForCommand
        }
        root.addView(muteForCommand)
        root.addView(button("Check the TV listings") { checkListings() })

        root.addView(label("Look up a show in the listings", 16f))
        val lookup = field("", "e.g. The Middle")
        root.addView(lookup)
        val lookupResult = label("", 15f, bold = false).apply { setTextIsSelectable(true) }
        root.addView(button("Look it up") {
            val q = lookup.text.toString().trim()
            if (q.isNotEmpty()) {
                save()
                lookupResult.text = "Looking…"
                worker.execute {
                    val msg = Runner(prefs, filesDir).lookUp(q)
                    ui.post { lookupResult.text = msg }
                }
            }
        })
        root.addView(lookupResult)

        root.addView(label("Antenna listings (Schedules Direct)"))
        root.addView(label("Sign up at schedulesdirect.org, then enter the same username and password here and tap Connect. Your password is stored only in scrambled form.", 15f, bold = false))
        sdUser = field(prefs.sdUser, "Schedules Direct username"); root.addView(sdUser)
        sdPass = field("", if (prefs.sdPasswordHash.isEmpty()) "Schedules Direct password" else "saved (type again only to change it)").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(sdPass)
        root.addView(CheckBox(this).apply {
            text = "Show the password while I type it"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setOnCheckedChangeListener { _, on ->
                sdPass.inputType = InputType.TYPE_CLASS_TEXT or
                    (if (on) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD)
                sdPass.setSelection(sdPass.text.length)
            }
        })
        root.addView(label("ZIP code for your antenna channels", 15f, bold = false))
        sdZip = field(prefs.sdZip, "ZIP code", numeric = true); root.addView(sdZip)
        root.addView(button("Connect to Schedules Direct and download listings") { connectSd() })
        root.addView(button("Choose antenna channels to add to my Channels list…") { addAntennaChannels() })
        root.addView(button("Fill in names for my channels") { fillInNames() })
        root.addView(button("Put channels with the same name in my list") { addSameNamed() })
        root.addView(button("Remove the antenna channels that were added automatically") { removeAutoAdded() })
        onlyMine = CheckBox(this).apply {
            text = "Only suggest antenna channels that are in my Channels list"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isChecked = prefs.onlyMyChannels
        }
        root.addView(onlyMine)
        root.addView(label("Channels your TV doesn't get"))
        root.addView(label("The app never suggests these. Separate with commas, e.g. 14.1, 27.1. You can also say: we don't get that channel.", 15f, bold = false))
        hidden = field(prefs.hiddenChannels, "e.g. 14.1, 27.1"); root.addView(hidden)

        root.addView(label("Channels"))
        root.addView(label("One per line: the number, an equals sign, then the names you might say. For example:\n9.1 = 9&10, nine and ten, 9&10 News", 15f, bold = false))
        channels = EditText(this).apply {
            setText(prefs.channelsText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 8
            setHorizontallyScrolling(false)
        }
        root.addView(channels)
        val listCheck = label("", 15f, bold = false)
        root.addView(button("Check my channel list") {
            val parsed = CommandParser.parseChannels(channels.text.toString())
            val skipped = channels.text.toString().lines().filter { l ->
                val t = l.substringBefore('#').trim()
                t.isNotEmpty() && CommandParser.parseChannelLine(l) == null
            }
            listCheck.text = "I read ${parsed.size} channels: " + parsed.joinToString(", ") { it.number } +
                (if (skipped.isEmpty()) "" else "\nI couldn't read these lines: " + skipped.joinToString(" | "))
            save()
        })
        root.addView(listCheck)
        root.addView(button("Reset channel list to the example") { channels.setText(Prefs.DEFAULT_CHANNELS) })

        root.addView(label("TV settings this app needs", 18f))
        root.addView(label(
            "• To turn the TV ON by voice: TV Settings → General → Network → Expert Settings → Power On with Mobile → On.\n" +
                "• If the Roku doesn't respond: Roku Settings → System → Advanced system settings → Control by mobile apps → Network access → Permissive.\n" +
                "• Give the TV and Roku fixed addresses in your router if they keep changing.",
            15f, bold = false
        ))

        root.addView(label("Move settings to another device"))
        root.addView(label("Copy settings puts them on the clipboard and lets you send them to yourself (email, text). On the other device, copy that text, then tap Paste settings. The Schedules Direct password isn't included; type it again there.", 15f, bold = false))
        root.addView(button("Copy settings") { copySettings() })
        root.addView(button("Paste settings") { pasteSettings() })

        root.addView(label("Version ${packageManager.getPackageInfo(packageName, 0).versionName}", 14f, bold = false))

        return ScrollView(this).apply { addView(root) }
    }

    private fun findDevices() {
        status.text = "Looking on the Wi-Fi… (about 5 seconds)"
        worker.execute {
            val found = try { Discovery.scan(this) } catch (e: Exception) { emptyList() }
            ui.post {
                if (found.none { it.kind == "samsung" } && prefs.samsungIp.isNotEmpty()) {
                    // Found nothing for the TV: check whether it's on the network but refusing.
                    worker.execute {
                        val refused = try {
                            java.net.Socket().use { it.connect(java.net.InetSocketAddress(prefs.samsungIp, 8001), 3000) }
                            false
                        } catch (e: Exception) { SamsungTv.refused(e) }
                        if (refused) ui.post { status.text = status.text.toString() + "\n\n" + SamsungTv.REFUSED_TIP }
                    }
                }
                if (found.isEmpty()) {
                    status.text = "Didn't find anything. Make sure the TV is on and the tablet is on the same Wi-Fi, then try again. You can also type the addresses below."
                    return@post
                }
                val tvs = found.filter { it.kind == "samsung" }
                val rokus = found.filter { it.kind == "roku" }
                if (tvs.size == 1) tvIp.setText(tvs[0].ip)
                if (rokus.size == 1) rokuIp.setText(rokus[0].ip)
                status.text = "Found:\n" + found.joinToString("\n") { it.label }
                if (tvs.size > 1 || rokus.size > 1) {
                    val items = found.map { it.label }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("Tap the ones that are yours")
                        .setItems(items) { _, which ->
                            val f = found[which]
                            if (f.kind == "samsung") tvIp.setText(f.ip) else rokuIp.setText(f.ip)
                        }
                        .setPositiveButton("Done", null)
                        .show()
                }
                save()
            }
        }
    }

    private fun pairTv() {
        save()
        status.text = "Connecting… If a box appears on the TV, choose Allow with the TV remote."
        worker.execute {
            val tv = SamsungTv(prefs)
            val msg = try {
                tv.ensureConnected(40)
                tv.status()
                tv.reset()
                "Paired with the TV. ✔"
            } catch (e: TvException) {
                e.message ?: "Couldn't pair."
            }
            ui.post { status.text = msg }
        }
    }

    private fun connectSd() {
        save()
        status.text = "Connecting to Schedules Direct and downloading two days of listings… (this can take a minute)"
        worker.execute {
            val msg = Runner(prefs, filesDir).connectSchedulesDirect()
            ui.post { status.text = msg }
        }
    }

    /** Shows Schedules Direct's antenna channels with checkboxes; adds only the ones picked. */
    private fun addAntennaChannels() {
        save()
        val sd = SchedulesDirect(prefs, filesDir)
        val have = CommandParser.parseChannels(prefs.channelsText).map { it.number }.toSet()
        val candidates = sd.allChannels().filter { it.number !in have && it.number !in prefs.hiddenSet }
        if (candidates.isEmpty()) {
            status.text = "Nothing to add. Connect to Schedules Direct first, or every antenna channel is already in your list."
            return
        }
        val labels = candidates.map { c -> "${c.number}  " + sd.namesFor(c).distinctBy { it.lowercase() }.joinToString(", ") }.toTypedArray()
        val picked = BooleanArray(candidates.size)
        AlertDialog.Builder(this)
            .setTitle("Tick the channels your TV gets")
            .setMultiChoiceItems(labels, picked) { _, which, on -> picked[which] = on }
            .setPositiveButton("Add these") { _, _ ->
                val lines = candidates.filterIndexed { i, _ -> picked[i] }.map { c ->
                    "${c.number} = " + sd.namesFor(c).filter { !it.endsWith(" Affiliate") }.distinctBy { it.lowercase() }.joinToString(", ")
                }
                if (lines.isNotEmpty()) {
                    channels.setText(channels.text.toString().trimEnd() + "\n" + lines.joinToString("\n") + "\n")
                    save()
                }
                status.text = "Added ${lines.size} channels. Add any names you'd say after the commas, like Cozi or ION."
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Adds Schedules Direct's names to channels already in the list ("9.3" -> "9.3 = WWTVDT3, MeTV"). */
    private fun fillInNames() {
        save()
        val sd = SchedulesDirect(prefs, filesDir)
        val byNumber = sd.allChannels().associateBy { it.number }
        if (byNumber.isEmpty()) {
            status.text = "Connect to Schedules Direct first, so I have the channel names."
            return
        }
        var changed = 0
        val out = channels.text.toString().lines().map { line ->
            val ch = CommandParser.parseChannelLine(line) ?: return@map line
            val sdc = byNumber[ch.number] ?: return@map line
            val have = ch.names.map { it.lowercase() }.toSet()
            val extra = sd.namesFor(sdc).filter { !it.endsWith(" Affiliate") }
                .distinctBy { it.lowercase() }.filter { it.lowercase() !in have }
            if (extra.isEmpty()) return@map line
            changed++
            // Keep any note after a # on the line.
            val note = line.substringAfter('#', "").let { if (it.isNotEmpty()) "  #$it" else "" }
            "${ch.number} = " + (ch.names + extra).joinToString(", ") + note
        }
        channels.setText(out.joinToString("\n"))
        save()
        status.text = if (changed == 0) "Your channels already have all the names Schedules Direct knows."
        else "Added names to $changed of your channels. Your own names were kept, and they come first."
    }

    /**
     * Finds Samsung TV Plus channels named the same as one of the user's antenna channels (e.g. ION)
     * and adds them under their own names ("1510 = TV Plus ION, Samsung ION") so both can be asked for.
     */
    private fun addSameNamed() {
        save()
        status.text = "Comparing your antenna channels with Samsung TV Plus…"
        worker.execute {
            val msg = try {
                val mine = CommandParser.parseChannels(prefs.channelsText)
                val antennaNames = mine.filter { (it.number.toDoubleOrNull() ?: 0.0) < 1000 }
                    .flatMap { ch -> ch.names.map { it to ch.number } }
                // Forgiving comparison: ignore punctuation, spaces, and words like TV/Television/Network/Channel.
                // Forgiving comparison: only the part before a colon ("ION: Independent Television" -> "ION"),
                // no spaces or punctuation, and no trailing Network/Television/TV/Channel ("Me TV Network" = "MeTV").
                fun key(x: String): String {
                    var k = Text.normalize(x.substringBefore(':')).replace(" ", "")
                    for (suffix in listOf("network", "television", "affiliate", "channel", "tv")) k = k.removeSuffix(suffix)
                    return k.removePrefix("the")
                }
                val haveNumbers = mine.map { it.number }.toSet()
                val plus = Listings(filesDir, prefs).tvPlusChannels()
                val lines = ArrayList<String>()
                val report = ArrayList<String>()
                for (p in plus) {
                    if (p.number in haveNumbers) continue
                    val match = antennaNames.firstOrNull { (n, _) -> key(n).length >= 2 && key(n) == key(p.name) } ?: continue
                    lines.add("${p.number} = TV Plus ${p.name}, Samsung ${p.name}")
                    report.add("${p.name}: ${match.second} on the antenna, ${p.number} on TV Plus")
                }
                val compared = "\nNames I compared from your antenna channels: " +
                    antennaNames.joinToString(", ") { "${it.second} \"${it.first}\"" }
                if (lines.isEmpty()) "No new matches with Samsung TV Plus channels." + compared else {
                    ui.post {
                        channels.setText(channels.text.toString().trimEnd() +
                            "\n# Samsung TV Plus channels with the same name as an antenna channel\n" + lines.joinToString("\n") + "\n")
                        save()
                    }
                    "Added ${lines.size}. Say \"TV Plus\" or \"Samsung\" before the name to get these.\n" + report.joinToString("\n") + compared
                }
            } catch (e: Exception) {
                e.message ?: "Couldn't load the Samsung TV Plus channels."
            }
            ui.post { status.text = msg }
        }
    }

    /** Removes lines that "Add my antenna channels" put in automatically, keeping ones the user typed or edited. */
    private fun removeAutoAdded() {
        save()
        val sd = SchedulesDirect(prefs, filesDir)
        val byNumber = sd.allChannels().associateBy { it.number }
        var removed = 0
        val kept = channels.text.toString().lines().filter { line ->
            if (line.trim().startsWith("# Antenna channels from Schedules Direct")) { removed++; return@filter false }
            val ch = CommandParser.parseChannelLine(line) ?: return@filter true
            val sdc = byNumber[ch.number] ?: return@filter true
            val auto = sd.namesFor(sdc).map { it.lowercase() }.toSet()
            val generated = ch.names.isNotEmpty() && ch.names.all { it.lowercase() in auto }
            if (generated) removed++
            !generated
        }
        channels.setText(kept.joinToString("\n"))
        save()
        status.text = "Removed $removed automatically added lines. Lines with names you typed yourself were kept. Tap \"Check my channel list\" to see what's left."
    }

    private fun copySettings() {
        save()
        val text = "TV Voice Remote settings (paste into the app's Settings > Paste settings):\n" + prefs.exportText()
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("TV Voice Remote settings", text))
        status.text = "Settings copied. Choose where to send them, or just paste them on the other device."
        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "TV Voice Remote settings")
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        startActivity(android.content.Intent.createChooser(share, "Send settings to…"))
    }

    private fun pasteSettings() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            status.text = "The clipboard is empty. Copy the settings text first (long-press it in the email or message and choose Copy)."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Replace this device's settings?")
            .setMessage("This replaces the TV and Roku addresses, channel list and other settings on this device with the copied ones.")
            .setPositiveButton("Replace") { _, _ ->
                try {
                    val n = prefs.importText(text)
                    skipSave = true
                    android.widget.Toast.makeText(this,
                        "Pasted $n settings. Now tap Pair with the TV, then type your Schedules Direct password and tap Connect.",
                        android.widget.Toast.LENGTH_LONG).show()
                    recreate()
                } catch (e: TvException) {
                    status.text = e.message ?: "Couldn't paste those settings."
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun checkListings() {
        status.text = "Downloading the Samsung TV Plus listings…"
        worker.execute {
            val msg = Runner(prefs, filesDir).listingsStatus()
            ui.post { status.text = msg }
        }
    }

    private fun testSamsungSearch() {
        save()
        status.text = "Watch the TV: it should go to Search and type NCIS…"
        worker.execute {
            val msg = Runner(prefs, filesDir).testSamsungSearch()
            ui.post { status.text = msg }
        }
    }

    private fun testRoku() {
        save()
        status.text = "Checking the Roku…"
        worker.execute {
            val msg = try {
                val apps = Roku(prefs).apps()
                "The Roku answered. It has ${apps.size} apps: " + apps.take(12).joinToString(", ") { it.second }
            } catch (e: TvException) {
                e.message ?: "Couldn't reach the Roku."
            }
            ui.post { status.text = msg }
        }
    }
}
