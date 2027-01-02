/**
 *  Vacation Lighting Simulator
 *
 *  Makes the house look lived-in while no one is home. During an evening window
 *  (and an optional morning window) it turns a random set of lights on and off at
 *  random intervals, keeps porch/outdoor lights on steadily, and shuts everything
 *  down at a randomized "lights-out" time with staggered turn-offs.
 *
 *  Activation: hub mode, all presence sensors away, a "Vacation" switch, or any
 *  combination (any/all), with an optional date range. Sends alerts through Hubitat
 *  notification devices and/or Twilio SMS.
 *
 *  ---------------------------------------------------------------------------------
 *  Version history
 *  1.2.0  2027-01-01  Fixes
 *                     - "Stop simulation now" stays stopped for the rest of that
 *                       session; tapping Done used to start it again
 *                     - The daily plan no longer adds a second copy of a session that
 *                       is already planned
 *                     - Alerts and welcome lights follow the date range
 *                     - One failing welcome light no longer stops the rest of the
 *                       arrival handling
 *                     - Tapping Done no longer cancels waiting text retries or the
 *                       staggered lights-out
 *                     Adds
 *                     - Waits 5 minutes (adjustable) before going active, so a
 *                       short presence or mode blip is ignored
 *                     - Twilio API Key support, settings checks, masked phone
 *                       numbers in logs, and Twilio's own reason for a failed text
 *  1.1.0  2026-12-27  Fixes
 *                     - A missed lights-out (hub off or restarting) no longer blocks
 *                       every later session; sessions also recover after a restart
 *                     - Lights waiting for their staggered lights-out no longer go off
 *                       on someone who has just arrived
 *                     - Welcome lights stay on when they're also simulated lights
 *                     - Runs single-threaded so lights switched at the same moment
 *                       can't be forgotten and left on
 *                     - "App enabled" off also stops alerts and welcome lights
 *                     - Start now without a lights-out time logs a clear warning
 *                     - Failed texts are retried after 1 and 5 minutes when the
 *                       problem is temporary; one failing device doesn't stop others
 *                     - Colors readable in the hub's dark mode; added importUrl
 *  1.0.0  2026-12-19  Initial release
 *                     - Evening window: sunset (+/- offset) or fixed start time
 *                     - Optional morning window
 *                     - Random start/end jitter, random cycle intervals
 *                     - Min/max lights on at once, optional dim level
 *                     - Steady lights (porch/outdoor) for the whole window
 *                     - Staggered lights-out
 *                     - Mode / presence / switch activation with any/all logic
 *                     - Optional date range
 *                     - Welcome lights on arrival after dark
 *                     - Hubitat notifications + Twilio SMS, custom messages,
 *                       daily message cap
 *                     - Start now / Stop now / Test notification buttons
 *  ---------------------------------------------------------------------------------
 *
 *  Licensed under the Apache License, Version 2.0
 */

import groovy.transform.Field

@Field static final String APP_VERSION = "1.2.0"
@Field static final String APP_DATE    = "2027-01-01"
@Field static final long   DAY_MS      = 86400000L
@Field static final List   SMS_RETRY   = [60, 300]     // seconds before each retry of a failed text

definition(
    name:        "Vacation Lighting Simulator",
    namespace:   "rdrcode",
    author:      "rdrcode",
    description: "Randomized lighting schedule that makes the house look occupied while you're away.",
    category:    "Safety & Security",
    iconUrl:     "",
    iconX2Url:   "",
    singleInstance: false,
    singleThreaded: true,
    importUrl:   "https://raw.githubusercontent.com/rdrivas43/Hubitat-Vacation-Lighting-Simulator/main/Vacation_Lighting_Simulator.groovy"
)

preferences {
    page(name: "mainPage")
    page(name: "activationPage")
    page(name: "lightsPage")
    page(name: "schedulePage")
    page(name: "notifyPage")
}

/* ================================================================================
 *  PAGES
 * ================================================================================ */

def mainPage() {
    dynamicPage(name: "mainPage", title: "<b>Vacation Lighting Simulator</b> <small>v${APP_VERSION}</small>",
                install: true, uninstall: true) {
        section("<b>Status</b>") {
            paragraph statusHtml()
        }
        section("<b>Setup</b>") {
            href "activationPage", title: "When to run",               description: activationSummary()
            href "lightsPage",     title: "Lights",                    description: lightsSummary()
            href "schedulePage",   title: "Schedule & randomization",  description: scheduleSummary()
            href "notifyPage",     title: "Notifications",             description: notifySummary()
        }
        section("<b>Controls</b>") {
            paragraph "<small>Start now runs the simulation immediately until the next lights-out time, " +
                      "regardless of activation conditions. Stop now ends the current session " +
                      "and keeps it off until the next window.</small>"
            input "btnStartNow",   "button", title: "Start simulation now"
            input "btnStopNow",    "button", title: "Stop simulation now"
            input "btnTestNotify", "button", title: "Send test notification"
        }
        section("<b>App options</b>") {
            label title: "App name", required: false
            input "appEnabled", "bool", title: "App enabled", defaultValue: true
            input "logEnable",  "bool", title: "Enable debug logging", defaultValue: false
        }
    }
}

def activationPage() {
    dynamicPage(name: "activationPage", title: "When to run") {
        section("<b>Activation conditions</b>") {
            paragraph "The simulation runs during its scheduled windows whenever these conditions are met."
            input "activeModes", "mode", title: "Run when hub mode is any of", multiple: true, required: false
            input "presenceSensors", "capability.presenceSensor", title: "Run when ALL of these are away",
                  multiple: true, required: false
            input "vacationSwitch", "capability.switch",
                  title: "Run when this switch is on (e.g. a virtual \"Vacation\" switch)", required: false
            input "conditionLogic", "enum", title: "If more than one condition is set, require",
                  options: ["any": "Any condition", "all": "All conditions"], defaultValue: "any"
            input "awayDelay", "number", title: "Wait this many minutes before going active after presence or mode changes (0 = right away)",
                  description: "Ignores short blips. Arrivals and the Vacation switch always act right away.", defaultValue: 5, range: "0..120"
        }
        section("<b>Optional date range</b>") {
            input "useDateRange", "bool", title: "Only run between specific dates", defaultValue: false,
                  submitOnChange: true
            if (useDateRange) {
                input "rangeStart", "date", title: "First night", required: true
                input "rangeEnd",   "date", title: "Last night (the window that starts this evening is included)",
                      required: true
            }
        }
        section("<b>Coming home</b>") {
            input "offOnDeactivate", "bool",
                  title: "Turn off lights this app turned on when the conditions end (someone arrives, mode changes)",
                  defaultValue: true
            input "welcomeLights", "capability.switch",
                  title: "Turn on these lights when someone arrives after dark (optional)",
                  multiple: true, required: false
        }
    }
}

def lightsPage() {
    dynamicPage(name: "lightsPage", title: "Lights") {
        section("<b>Random lights</b>") {
            paragraph "These turn on and off at random so rooms appear to be in use."
            input "randomLights", "capability.switch", title: "Lights to cycle randomly", multiple: true, required: true
            input "minOn", "number", title: "Minimum lights on at once", defaultValue: 1, range: "0..50"
            input "maxOn", "number", title: "Maximum lights on at once", defaultValue: 3, range: "1..50"
            input "dimLevel", "number", title: "Dimmer level for dimmable lights (blank = just turn on)",
                  range: "1..100", required: false
        }
        section("<b>Steady lights</b>") {
            input "steadyLights", "capability.switch",
                  title: "Lights that stay on for the whole window (porch, outdoor, foyer)",
                  multiple: true, required: false
        }
    }
}

def schedulePage() {
    dynamicPage(name: "schedulePage", title: "Schedule & randomization") {
        section("<b>Evening start</b>") {
            input "startType", "enum", title: "Start the evening at",
                  options: ["sunset": "Sunset", "time": "A specific time"], defaultValue: "sunset", submitOnChange: true
            if (startType == "time") {
                input "startTime", "time", title: "Start time", required: true
            } else {
                input "sunsetOffset", "number", title: "Minutes after sunset (negative = before)",
                      defaultValue: 0, range: "-180..180"
            }
            input "startRandom", "number", title: "Randomize start by up to ± minutes", defaultValue: 15, range: "0..120"
        }
        section("<b>Lights-out</b>") {
            input "endTime", "time", title: "Lights-out time", required: true
            input "endRandom", "number", title: "Randomize lights-out by up to ± minutes", defaultValue: 20, range: "0..120"
            input "endStagger", "number", title: "Spread the final turn-offs over up to N minutes",
                  defaultValue: 10, range: "0..60"
        }
        section("<b>Cycling</b>") {
            input "minInterval", "number", title: "Minimum minutes between changes", defaultValue: 10, range: "1..240"
            input "maxInterval", "number", title: "Maximum minutes between changes", defaultValue: 30, range: "1..240"
        }
        section("<b>Morning session (optional)</b>") {
            input "useMorning", "bool", title: "Also run a short morning session", defaultValue: false, submitOnChange: true
            if (useMorning) {
                input "morningStart",  "time",   title: "Morning start", required: true
                input "morningEnd",    "time",   title: "Morning end",   required: true
                input "morningRandom", "number", title: "Randomize morning times by up to ± minutes",
                      defaultValue: 10, range: "0..60"
            }
        }
    }
}

def notifyPage() {
    dynamicPage(name: "notifyPage", title: "Notifications") {
        section("<b>Hubitat notifications</b>") {
            input "notifyDevices", "capability.notification", title: "Notification devices (Hubitat app, Pushover, etc.)",
                  multiple: true, required: false
        }
        section("<b>Twilio SMS</b>") {
            input "useTwilio", "bool", title: "Send SMS through Twilio", defaultValue: false, submitOnChange: true
            if (useTwilio) {
                input "twilioSid",   "text",     title: "Account SID (starts with AC)", required: true, submitOnChange: true
                input "twilioKeySid", "text",    title: "API Key SID (starts with SK). Recommended; leave blank to use the Auth Token",
                      required: false, submitOnChange: true
                input "twilioToken", "password", title: "API Key Secret (or Auth Token if there's no API Key)", required: true, submitOnChange: true
                input "twilioFrom",  "text",     title: "From number (E.164, e.g. +16175551234)", required: true, submitOnChange: true
                input "twilioTo",    "text",     title: "To number(s), comma-separated (E.164)",  required: true, submitOnChange: true
                twilioProblems().each { paragraph "<span style='color:#e0483a'><b>Check:</b> ${it}</span>" }
            }
        }
        section("<b>What to send</b>") {
            input "notifyOnActivate",   "bool", title: "When vacation lighting becomes active",   defaultValue: true
            input "notifyOnDeactivate", "bool", title: "When vacation lighting turns off",         defaultValue: true
            input "notifyNightly",      "bool", title: "Each time a session starts (with tonight's lights-out time)",
                  defaultValue: false
            input "notifyArrival",      "bool", title: "When welcome lights turn on",              defaultValue: false
        }
        section("<b>Messages</b>") {
            paragraph "<small>Placeholders: %reason% (what changed), %end% (lights-out time), %app% (app name)</small>"
            input "msgPrefix",     "text", title: "Prefix for all messages", defaultValue: "[Vacation Lights]", required: false
            input "msgActivate",   "text", title: "Activated message",
                  defaultValue: "Vacation lighting is ACTIVE (%reason%).", required: false
            input "msgDeactivate", "text", title: "Deactivated message",
                  defaultValue: "Vacation lighting is OFF (%reason%).", required: false
            input "msgNightly",    "text", title: "Session started message",
                  defaultValue: "Lighting simulation started. Lights out around %end%.", required: false
            input "maxMsgsPerDay", "number", title: "Maximum messages per day (0 = no limit)", defaultValue: 10,
                  range: "0..100"
        }
    }
}

/* ================================================================================
 *  LIFECYCLE
 * ================================================================================ */

def installed() {
    log.info "${app.label ?: 'Vacation Lighting Simulator'} installed (v${APP_VERSION})"
    initialize()
}

def updated() {
    log.info "${app.label ?: 'Vacation Lighting Simulator'} updated (v${APP_VERSION})"
    unsubscribe()
    // Only the timers set up again below. Text retries and staggered turn-offs must survive tapping Done.
    ["cycleLights", "windowStartHandler", "windowEndHandler", "dailyPlan", "recover", "activateIfStillAway", "logsOff"].each { unschedule(it) }
    // Rebuild windows from the new settings, but keep any manual session that's running
    state.windows = (state.windows ?: []).findAll { it.type == "manual" && (it.end as Long) > now() }
    initialize()
}

def uninstalled() {
    unschedule()
}

def initialize() {
    state.version = APP_VERSION
    if (state.trackedOn == null) state.trackedOn = []

    subscribe(location, "mode", conditionHandler)
    if (presenceSensors) subscribe(presenceSensors, "presence", conditionHandler)
    if (vacationSwitch)  subscribe(vacationSwitch, "switch", conditionHandler)
    subscribe(location, "systemStart", hubRestarted)

    // Plan each day's windows shortly after midnight
    schedule("0 5 0 * * ?", "dailyPlan")

    state.remove("activatePending")
    state.wasActive = activeNow()
    buildAndSchedule(true)
    resumeIfNeeded()
    if (logEnable) runIn(1800, "logsOff")
}

// Timers that came due while the hub was down may be lost, so check again once devices have settled
def hubRestarted(evt) {
    runIn(60, "recover")
}

def recover() {
    closeStaleSession()
    state.remove("activatePending")
    buildAndSchedule(false)
    state.wasActive = activeNow()
    resumeIfNeeded()
}

// Ends a session whose lights-out never ran; otherwise it would block every later session
private void closeStaleSession() {
    if (!state.activeWindow) return
    Map w = findWindow(state.activeWindow)
    if (w && now() < (w.end as Long)) return
    log.warn "Session ${state.activeWindow} missed its lights-out; ending it now"
    stopSession(true, !conditionsMet(), 0)
}

def logsOff() {
    log.warn "Debug logging disabled"
    app.updateSetting("logEnable", [value: "false", type: "bool"])
}

/* ================================================================================
 *  WINDOW PLANNING
 * ================================================================================ */

def dailyPlan() {
    logDebug "Daily planning"
    closeStaleSession()
    buildAndSchedule(false)
    // The date range can start or end without any device changing. Logged only: nobody wants a text at midnight.
    boolean active = activeNow()
    if (useDateRange && active != (state.wasActive ?: false) && !activationPending()) {
        state.wasActive = active
        log.info "Vacation lighting ${active ? 'ACTIVE (date range started)' : 'OFF (date range ended)'}"
    }
}

/**
 * Builds yesterday's and today's windows (yesterday covers windows that run past midnight),
 * keeps windows already planned so their random times don't change, and schedules
 * start/end handlers.
 */
private void buildAndSchedule(boolean rescheduleAll) {
    long nowMs = now()
    List existing = (state.windows ?: []).findAll { (it.end as Long) > nowMs }
    List keys = existing.collect { it.key }
    List added = []

    [-1, 0].each { int off ->
        buildWindows(off).each { Map w ->
            if ((w.end as Long) > nowMs && !(w.key in keys)) {
                existing << w
                added << w
                keys << w.key
            }
        }
    }
    state.windows = existing.sort { it.start as Long }

    List toSchedule = rescheduleAll ? existing : added
    toSchedule.each { Map w ->
        if ((w.start as Long) > nowMs) {
            runOnce(new Date(w.start as Long), "windowStartHandler", [data: [key: w.key], overwrite: false])
        }
        runOnce(new Date(w.end as Long), "windowEndHandler", [data: [key: w.key], overwrite: false])
        logDebug "Scheduled ${w.key}: ${fmt(w.start)} → ${fmt(w.end)}"
    }
}

private List buildWindows(int dayOffset) {
    List list = []
    if (!endTime) return list
    def tz = location.timeZone
    Date day = new Date(now() + dayOffset * DAY_MS)
    String dayStr = day.format("yyyy-MM-dd", tz)

    // ---- Evening ----
    Date start
    if ((startType ?: "sunset") == "time" && startTime) {
        start = timeOnDay(startTime, dayOffset)
    } else {
        def ss = getSunriseAndSunset(date: day, sunsetOffset: safeInt(sunsetOffset, 0))
        start = ss.sunset
    }
    Date end = timeOnDay(endTime, dayOffset)
    if (end.time <= start.time) end = new Date(end.time + DAY_MS)   // lights-out after midnight
    start = jitter(start, safeInt(startRandom, 15))
    end   = jitter(end,   safeInt(endRandom, 20))
    if (end.time > start.time + 60000L) {
        list << [key: "evening-${dayStr}".toString(), type: "evening", day: dayStr, start: start.time, end: end.time]
    }

    // ---- Morning ----
    if (useMorning && morningStart && morningEnd) {
        int mr = safeInt(morningRandom, 10)
        Date ms = jitter(timeOnDay(morningStart, dayOffset), mr)
        Date me = jitter(timeOnDay(morningEnd, dayOffset), mr)
        if (me.time > ms.time + 60000L) {
            list << [key: "morning-${dayStr}".toString(), type: "morning", day: dayStr, start: ms.time, end: me.time]
        }
    }
    return list
}

/* ================================================================================
 *  SCHEDULE HANDLERS
 * ================================================================================ */

def windowStartHandler(data) {
    Map w = findWindow(data?.key)
    if (!w) return
    closeStaleSession()
    if (state.activeWindow) {
        logDebug "Window ${w.key} start skipped; ${state.activeWindow} already running"
        return
    }
    if (shouldRun(w)) beginWindow(w.key)
    else logDebug "Window ${w.key} start: conditions not met"
}

def windowEndHandler(data) {
    String key = data?.key
    if (key && state.activeWindow == key) {
        log.info "Lights-out for ${key}"
        stopSession(true, false, safeInt(endStagger, 10))
    }
    pruneWindows()
}

private void resumeIfNeeded() {
    if (state.activeWindow) {
        Map w = findWindow(state.activeWindow)
        if (w && shouldRun(w) && now() < (w.end as Long)) {
            scheduleNextCycle(30)
            return
        }
        stopSession(true, !conditionsMet(), 0)     // someone may be home: leave lights they turned on
    }
    Map cur = currentWindow()
    if (cur && shouldRun(cur)) beginWindow(cur.key)
}

/* ================================================================================
 *  SESSIONS
 * ================================================================================ */

private void beginWindow(String key) {
    Map w = findWindow(key)
    if (!w || state.activeWindow == key) return
    state.activeWindow = key
    log.info "Starting lighting session ${key} (lights out ~${fmt(w.end)})"

    // Steady lights come on over the first couple of minutes
    steadyLights?.each { queueAction(it, "on", randInt(0, 120)) }
    // First random change shortly after start
    scheduleNextCycle(randInt(15, 120))

    if (notifyNightly && w.type != "manual") {
        sendAlert(fillMsg(msgNightly ?: "Lighting simulation started. Lights out around %end%.", "", w.end as Long))
    }
}

/**
 * @param turnOff      turn lights off
 * @param onlyTracked  only turn off lights this app turned on (used when someone comes home)
 * @param staggerMin   spread turn-offs over up to N minutes
 */
private void stopSession(boolean turnOff, boolean onlyTracked, Integer staggerMin) {
    String key = state.activeWindow
    state.activeWindow = null
    unschedule("cycleLights")
    unschedule("doAction")          // drop switches still waiting from this session
    if (key) log.info "Stopped lighting session ${key}"
    if (key?.startsWith("manual-")) {
        state.windows = (state.windows ?: []).findAll { it.key != key }
    }
    if (!turnOff) return

    int spread = Math.max(0, staggerMin ?: 0) * 60
    List tracked = (state.trackedOn ?: []).collect { it.toString() }
    allManaged().each { dev ->
        boolean isTracked = dev.id.toString() in tracked
        boolean isOn = dev.currentValue("switch") == "on"
        if (isTracked || (!onlyTracked && isOn)) {
            queueAction(dev, "off", spread > 0 ? randInt(0, spread) : 0)
        }
    }
}

private void manualStart() {
    if (!randomLights && !steadyLights) {
        log.warn "No lights selected"
        return
    }
    if (!endTime) {
        log.warn "Set a lights-out time under Schedule & randomization before starting a session"
        return
    }
    if (state.activeWindow) stopSession(false, false, 0)
    long nowMs = now()
    Date end = timeOnDay(endTime, 0)
    if (end.time <= nowMs) end = new Date(end.time + DAY_MS)
    String key = "manual-${nowMs}".toString()
    Map w = [key: key, type: "manual", force: true, day: new Date(nowMs).format("yyyy-MM-dd", location.timeZone),
             start: nowMs, end: end.time]
    List wins = state.windows ?: []
    wins << w
    state.windows = wins
    runOnce(end, "windowEndHandler", [data: [key: key], overwrite: false])
    log.info "Manual session started until ${fmt(end.time)}"
    beginWindow(key)
}

/* ================================================================================
 *  RANDOM CYCLING
 * ================================================================================ */

def cycleLights() {
    String key = state.activeWindow
    if (!key) return
    Map w = findWindow(key)
    if (!w || now() >= (w.end as Long)) return

    List lights = (randomLights ?: []) as List
    if (lights) {
        int maxN = Math.min(Math.max(safeInt(maxOn, 3), 1), lights.size())
        int minN = Math.min(Math.max(safeInt(minOn, 1), 0), maxN)
        int target = randInt(minN, maxN)

        List onNow  = lights.findAll { it.currentValue("switch") == "on" }
        List offNow = lights.findAll { it.currentValue("switch") != "on" }
        List toOn = [], toOff = []

        if (target > onNow.size()) {
            toOn = shuffled(offNow).take(target - onNow.size())
        } else if (target < onNow.size()) {
            toOff = shuffled(onNow).take(onNow.size() - target)
        } else if (onNow && offNow) {
            // Same count: swap one so a different room "gets used"
            toOff << shuffled(onNow)[0]
            toOn  << shuffled(offNow)[0]
        }

        toOff.each { queueAction(it, "off", randInt(0, 90)) }
        toOn.each  { queueAction(it, "on",  randInt(0, 90)) }
        logDebug "Cycle: target ${target}; on ${toOn*.displayName}; off ${toOff*.displayName}"
    }
    scheduleNextCycle()
}

private void scheduleNextCycle(Integer seconds = null) {
    if (!state.activeWindow) return
    int minI = Math.max(safeInt(minInterval, 10), 1)
    int maxI = Math.max(safeInt(maxInterval, 30), minI)
    int secs = seconds != null ? seconds : randInt(minI * 60, maxI * 60)
    Map w = findWindow(state.activeWindow)
    if (w && now() + secs * 1000L >= (w.end as Long)) return   // lights-out handler takes over
    runIn(secs, "cycleLights")
}

private void queueAction(dev, String action, int delaySec) {
    Map data = [id: dev.id.toString(), action: action, session: state.activeWindow]
    if (delaySec <= 0) doAction(data)
    else runIn(delaySec, "doAction", [data: data, overwrite: false])
}

def doAction(data) {
    def dev = allManaged().find { it.id.toString() == data.id }
    if (!dev) return
    List tracked = (state.trackedOn ?: []).collect { it.toString() }
    if (data.action == "on") {
        // Ignore stale "on" actions from a session that has since stopped
        if (data.session && data.session != state.activeWindow) return
        Integer lvl = dimLevel ? (dimLevel as Integer) : null
        try {
            if (lvl && dev.hasCommand("setLevel") && (randomLights?.find { it.id == dev.id })) dev.setLevel(lvl)
            else dev.on()
        } catch (e) { log.warn "${dev.displayName} could not be turned on: ${e.message}" }
        if (!(data.id in tracked)) tracked << data.id
    } else {
        try { dev.off() } catch (e) { log.warn "${dev.displayName} could not be turned off: ${e.message}" }
        tracked.remove(data.id)
    }
    state.trackedOn = tracked
}

/* ================================================================================
 *  ACTIVATION CONDITIONS
 * ================================================================================ */

def conditionHandler(evt) {
    logDebug "Event: ${evt.displayName ?: evt.name} ${evt.name} = ${evt.value}"
    boolean was = state.wasActive ?: false
    boolean active = activeNow()
    if (appEnabled == false) {
        state.wasActive = active
        return
    }

    // Welcome lights: someone arrives after dark while vacation lighting was active
    if (evt.name == "presence" && evt.value == "present" && was && welcomeLights && isDark()) {
        List welcomeIds = welcomeLights.collect { it.id.toString() }
        welcomeLights.each { d ->
            try { d.on() } catch (e) { log.warn "${d.displayName} could not be turned on: ${e.message}" }
        }
        // They're in real use now, so ending the session must not turn them off
        state.trackedOn = (state.trackedOn ?: []).collect { it.toString() }.findAll { !(it in welcomeIds) }
        log.info "Welcome lights on for ${evt.displayName}"
        if (notifyArrival) sendAlert("${evt.displayName} arrived; welcome lights on.")
    }

    if (!active && state.activatePending) {      // came back during the wait
        unschedule("activateIfStillAway")
        state.remove("activatePending")
        logDebug "Conditions ended during the wait; not going active"
    }
    if (active == was) return
    String reason = describeEvent(evt)

    if (active) {
        int delay = safeInt(awayDelay, 5)
        if (delay > 0 && evt.name != "switch") {
            if (!activationPending()) {
                state.activatePending = [at: now(), reason: reason]
                runIn(delay * 60, "activateIfStillAway")
                logDebug "Going active in ${delay} min if nothing changes (${reason})"
            }
            return
        }
        unschedule("activateIfStillAway")
        state.remove("activatePending")
        goActive(reason)
    } else {
        state.wasActive = false
        log.info "Vacation lighting OFF (${reason})"
        if (notifyOnDeactivate != false) sendAlert(fillMsg(msgDeactivate ?: "Vacation lighting is OFF (%reason%).", reason, null))
        Map cur = state.activeWindow ? findWindow(state.activeWindow) : null
        if (!cur?.force) {
            // Also covers someone arriving while the staggered lights-out is still running
            stopSession(offOnDeactivate != false, true, 0)
            if (offOnDeactivate == false) state.trackedOn = []
        }
    }
}

def activateIfStillAway() {
    String reason = state.activatePending?.reason ?: "conditions met"
    state.remove("activatePending")
    if (appEnabled == false || state.wasActive || !activeNow()) return
    goActive(reason)
}

private void goActive(String reason) {
    state.wasActive = true
    log.info "Vacation lighting ACTIVE (${reason})"
    if (notifyOnActivate != false) sendAlert(fillMsg(msgActivate ?: "Vacation lighting is ACTIVE (%reason%).", reason, null))
    Map cur = currentWindow()
    if (cur && shouldRun(cur) && !state.activeWindow) beginWindow(cur.key)
}

// Waiting to go active. Ignored once it's overdue, so a timer lost in a restart can't block sessions.
private boolean activationPending() {
    if (!state.activatePending) return false
    return now() - (state.activatePending.at as Long) < (safeInt(awayDelay, 5) + 2) * 60000L
}

// Conditions met, and today (or the session running now) is inside the date range
private boolean activeNow() {
    if (!conditionsMet()) return false
    if (inDateRange(new Date(now()).format("yyyy-MM-dd", location.timeZone))) return true
    Map cur = currentWindow()
    return cur != null && !cur.force && inDateRange(cur.day as String)
}

private boolean conditionsMet() {
    List results = []
    if (activeModes)     results << (location.mode in activeModes)
    if (presenceSensors) results << presenceSensors.every { it.currentValue("presence") != "present" }
    if (vacationSwitch)  results << (vacationSwitch.currentValue("switch") == "on")
    if (!results) return false
    return (conditionLogic == "all") ? results.every { it } : results.any { it }
}

private boolean shouldRun(Map w) {
    if (appEnabled == false) return false
    if (w?.force) return true
    if (w?.key in (state.stoppedKeys ?: [])) return false      // stopped by hand
    if (activationPending()) return false
    return conditionsMet() && inDateRange(w?.day as String)
}

private boolean inDateRange(String dayStr) {
    if (!useDateRange) return true
    if (!rangeStart || !rangeEnd || !dayStr) return false
    String s = rangeStart.toString().take(10)
    String e = rangeEnd.toString().take(10)
    return dayStr >= s && dayStr <= e
}

private boolean isDark() {
    def ss = getSunriseAndSunset()
    Date n = new Date()
    return n.after(ss.sunset) || n.before(ss.sunrise)
}

private String describeEvent(evt) {
    if (evt.name == "mode") return "mode changed to ${evt.value}"
    if (evt.name == "presence") return "${evt.displayName} ${evt.value == 'present' ? 'arrived' : 'left'}"
    if (evt.name == "switch") return "${evt.displayName} turned ${evt.value}"
    return "${evt.name} ${evt.value}"
}

/* ================================================================================
 *  BUTTONS
 * ================================================================================ */

def appButtonHandler(String btn) {
    switch (btn) {
        case "btnStartNow":
            manualStart()
            break
        case "btnStopNow":
            if (state.activeWindow) {
                // Remember every window that's open now, so Done or a restart doesn't start it again
                List open = (state.windows ?: []).findAll { !it.force && (it.start as Long) <= now() && now() < (it.end as Long) }*.key
                state.stoppedKeys = ((state.stoppedKeys ?: []) + open + [state.activeWindow]).unique().takeRight(6)
                stopSession(true, false, 0)
            }
            break
        case "btnTestNotify":
            sendAlert("Test notification from ${app.label ?: 'Vacation Lighting Simulator'} v${APP_VERSION}", true)
            break
    }
}

/* ================================================================================
 *  NOTIFICATIONS
 * ================================================================================ */

private void sendAlert(String msg, boolean bypassCap = false) {
    String today = new Date().format("yyyy-MM-dd", location.timeZone)
    if (state.msgDay != today) {
        state.msgDay = today
        state.msgCount = 0
    }
    int cap = safeInt(maxMsgsPerDay, 10)
    if (!bypassCap && cap > 0 && (state.msgCount ?: 0) >= cap) {
        log.warn "Daily message limit (${cap}) reached; not sent: ${msg}"
        return
    }
    state.msgCount = (state.msgCount ?: 0) + 1

    String full = "${msgPrefix ?: ''} ${msg}".trim()
    log.info "Notify: ${full}"
    notifyDevices?.each { d ->
        try { d.deviceNotification(full) } catch (e) { log.warn "Notification to ${d.displayName} failed: ${e.message}" }
    }
    if (useTwilio) sendTwilio(full)
}

private void sendTwilio(String msg) {
    List problems = twilioProblems()
    if (problems) {
        log.warn "Text not sent: ${problems.join('; ')}"
        return
    }
    smsRecipients().each { String to -> postSms([to: to, msg: msg, tries: 0]) }
}

private List smsRecipients() { (twilioTo ?: "").split(",").collect { it.replaceAll(/[\s().-]/, "") }.findAll { it }.unique() }

private List twilioProblems() {
    List p = []
    if (!twilioSid?.trim()?.startsWith("AC")) p << "Account SID should start with AC"
    if (twilioKeySid?.trim() && !twilioKeySid.trim().startsWith("SK")) p << "API Key SID should start with SK"
    if (!twilioToken?.trim()) p << "API Key Secret or Auth Token is missing"
    if (!(twilioFrom?.trim() ==~ /\+[1-9]\d{6,14}/)) p << "From number should look like +16175551234"
    if (!smsRecipients()) p << "add at least one number to text"
    smsRecipients().findAll { !(it ==~ /\+[1-9]\d{6,14}/) }.each { p << "the number ${mask(it)} should look like +16175551234".toString() }
    return p
}

private String mask(to) {
    String s = to?.toString() ?: ""
    return "***" + (s.length() > 4 ? s[-4..-1] : "")
}
private String maskNumbers(String s) { return (s ?: "").replaceAll(/(?:\+|%2B)\d{3,11}(\d{4})/, '***$1') }

// job: to, msg, tries (retries used so far)
private void postSms(Map job) {
    String sid = twilioSid.trim()
    String user = twilioKeySid?.trim() ?: sid          // API Key if there is one, else the Account SID
    String auth = "${user}:${twilioToken.trim()}".bytes.encodeBase64().toString()
    Map params = [
        uri:                "https://api.twilio.com",
        path:               "/2010-04-01/Accounts/${sid}/Messages.json",
        requestContentType: "application/x-www-form-urlencoded",
        contentType:        "application/json",
        headers:            [Authorization: "Basic ${auth}"],
        body:               "To=${enc(job.to)}&From=${enc(twilioFrom.trim())}&Body=${enc(job.msg)}".toString(),
        timeout:            20
    ]
    try {
        asynchttpPost("twilioCallback", params, job)
    } catch (e) {
        log.error "Twilio request to ${mask(job.to)} failed: ${e.message}"
    }
}

def retrySms(Map job) {
    if (!useTwilio || twilioProblems() || !(job.to in smsRecipients())) return   // settings changed meanwhile
    postSms(job)
}

def twilioCallback(resp, data) {
    int code = (resp.status ?: 0) as int
    if (code in [200, 201]) {
        logDebug "SMS to ${mask(data?.to)} accepted by Twilio"
        return
    }
    String err = ""
    try {
        Map body = parseJson(resp.getErrorData().toString()) as Map
        if (body?.message) err = "${body.message} (Twilio error ${body.code})"
    } catch (ignored) { }
    if (!err) try { err = resp.getErrorMessage() ?: "" } catch (ignored) { }
    err = maskNumbers(err)
    int tries = (data?.tries ?: 0) as int
    // 408 is also what a hub without internet gets. A rare duplicate text beats a missed alert.
    if ((code == 0 || code == 408 || code == 429 || code >= 500) && data?.msg && tries < SMS_RETRY.size()) {
        int wait = SMS_RETRY[tries] as int
        log.warn "Twilio SMS to ${mask(data.to)} failed: HTTP ${code} ${err}. Retrying in ${wait} seconds"
        runIn(wait, "retrySms", [overwrite: false, data: [to: data.to, msg: data.msg, tries: tries + 1]])
        return
    }
    log.warn "Twilio SMS to ${mask(data?.to)} failed: HTTP ${code} ${err}"
}

private String fillMsg(String template, String reason, Long endMs) {
    return template
        .replace("%reason%", reason ?: "")
        .replace("%end%", endMs ? fmtTime(endMs) : "")
        .replace("%app%", app.label ?: "Vacation Lighting Simulator")
}

/* ================================================================================
 *  STATUS / SUMMARIES
 * ================================================================================ */

private String statusHtml() {
    long nowMs = now()
    boolean cond = conditionsMet()
    String s = "<table style='width:100%'>"
    s += row("Conditions met", cond ? "<span style='color:#27925a'><b>Yes</b></span>" : "No")
    if (appEnabled == false) s += row("App", "<span style='color:#e0483a'><b>Disabled</b></span>")
    Map act = state.activeWindow ? findWindow(state.activeWindow) : null
    s += row("Session", act ? "<b>Running</b> (${act.type}) until ~${fmt(act.end)}" : "Not running")
    Map next = (state.windows ?: []).findAll { (it.start as Long) > nowMs }.min { it.start as Long }
    if (next) s += row("Next window", "${next.type}: ${fmt(next.start)} → ${fmt(next.end)}" +
                       (shouldRun(next) ? "" : " <small>(won't run unless conditions are met)</small>"))
    List onNames = allManaged().findAll { it.currentValue("switch") == "on" }*.displayName
    s += row("Managed lights on", onNames ? onNames.join(", ") : "none")
    s += row("Version", "${APP_VERSION} (${APP_DATE})")
    s += "</table>"
    return s
}

private String row(String k, String v) { "<tr><td style='width:40%'>${k}</td><td>${v}</td></tr>" }

private String activationSummary() {
    List parts = []
    if (activeModes)     parts << "Mode: ${activeModes.join(', ')}"
    if (presenceSensors) parts << "All away: ${presenceSensors.size()} sensor(s)"
    if (vacationSwitch)  parts << "Switch: ${vacationSwitch.displayName}"
    if (!parts) return "Not configured – tap to set up"
    String s = parts.join(conditionLogic == "all" ? " AND " : " OR ")
    if (useDateRange && rangeStart && rangeEnd) s += " | ${rangeStart.toString().take(10)} to ${rangeEnd.toString().take(10)}"
    return s
}

private String lightsSummary() {
    if (!randomLights) return "Not configured – tap to set up"
    String s = "${randomLights.size()} random (${safeInt(minOn, 1)}–${safeInt(maxOn, 3)} on)"
    if (steadyLights) s += ", ${steadyLights.size()} steady"
    return s
}

private String scheduleSummary() {
    if (!endTime) return "Not configured – tap to set up"
    String start = (startType == "time" && startTime) ? fmtTime(timeOnDay(startTime, 0).time) :
                   "Sunset${safeInt(sunsetOffset, 0) ? ' ' + (safeInt(sunsetOffset, 0) > 0 ? '+' : '') + safeInt(sunsetOffset, 0) + ' min' : ''}"
    String s = "${start} ±${safeInt(startRandom, 15)} → ${fmtTime(timeOnDay(endTime, 0).time)} ±${safeInt(endRandom, 20)} min; " +
               "changes every ${safeInt(minInterval, 10)}–${safeInt(maxInterval, 30)} min"
    if (useMorning) s += "; morning session on"
    return s
}

private String notifySummary() {
    List p = []
    if (notifyDevices) p << "${notifyDevices.size()} device(s)"
    if (useTwilio)     p << "Twilio SMS"
    return p ? p.join(", ") : "None"
}

/* ================================================================================
 *  HELPERS
 * ================================================================================ */

private Map findWindow(String key) {
    if (!key) return null
    return (state.windows ?: []).find { it.key == key }
}

private Map currentWindow() {
    long nowMs = now()
    List cur = (state.windows ?: []).findAll { (it.start as Long) <= nowMs && nowMs < (it.end as Long) }
    return cur.find { it.force } ?: (cur ? cur[0] : null)
}

private void pruneWindows() {
    long nowMs = now()
    state.windows = (state.windows ?: []).findAll { (it.end as Long) > nowMs || it.key == state.activeWindow }
}

private List allManaged() {
    List all = []
    if (randomLights) all.addAll(randomLights)
    if (steadyLights) steadyLights.each { d -> if (!all.find { it.id == d.id }) all << d }
    return all
}

private Date timeOnDay(String timeSetting, int dayOffset) {
    Date t = timeToday(timeSetting, location.timeZone)
    return new Date(t.time + dayOffset * DAY_MS)
}

private Date jitter(Date d, int maxMinutes) {
    if (maxMinutes <= 0) return d
    int delta = randInt(-maxMinutes, maxMinutes)
    return new Date(d.time + delta * 60000L)
}

private int randInt(int lo, int hi) {
    if (hi <= lo) return lo
    return lo + new Random().nextInt(hi - lo + 1)
}

private List shuffled(List src) {
    List l = new ArrayList(src)
    Collections.shuffle(l, new Random())
    return l
}

private int safeInt(val, int dflt) {
    if (val == null || val.toString().trim() == "") return dflt
    try { return val as Integer } catch (e) { return dflt }
}

private String enc(String s) { java.net.URLEncoder.encode(s ?: "", "UTF-8") }

private String fmt(ms)     { new Date(ms as Long).format("EEE h:mm a", location.timeZone) }
private String fmtTime(ms) { new Date(ms as Long).format("h:mm a", location.timeZone) }

private void logDebug(String msg) { if (logEnable) log.debug msg }
