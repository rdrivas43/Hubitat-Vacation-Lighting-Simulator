# Vacation Lighting Simulator for Hubitat

A Hubitat Elevation app that makes the house look lived-in while no one is home. It turns a random set of lights on and off through the evening, keeps porch and outdoor lights on, and shuts everything down at a slightly different time each night.

**Current version:** 1.2.0 (2027-01-01)

## Features

- **Runs when you're away:** by hub mode, presence sensors, a "Vacation" switch, or any combination, with an optional date range
- **Evening session** from sunset (with offset) or a set time until lights-out, plus an optional morning session
- **Random behavior:** start and end times, which lights are used, how many are on, and time between changes
- **Ignores short blips:** waits 5 minutes (adjustable) before going active
- **Steady lights** that stay on for the whole session
- **Staggered lights-out** so everything doesn't go dark at once
- **Welcome lights** when someone arrives after dark
- **Alerts** through Hubitat notification devices and/or Twilio SMS, with custom messages and a daily cap
- **Start now, Stop now and Test notification** buttons

## Install

**With Hubitat Package Manager:** choose **Install > From a URL** and paste:
`https://raw.githubusercontent.com/rdrivas43/Hubitat-Vacation-Lighting-Simulator/main/packageManifest.json`

**By hand:**

1. In Hubitat, open **Apps Code**, add a new app, choose **Import** and paste:
   `https://raw.githubusercontent.com/rdrivas43/Hubitat-Vacation-Lighting-Simulator/main/Vacation_Lighting_Simulator.groovy`
2. Save, then go to **Apps > Add User App > Vacation Lighting Simulator**.
3. Set **When to run**, **Lights** and **Schedule & randomization** (a lights-out time is required), then click **Done**.
4. Use **Start simulation now** to try it.

## Twilio

Enter your Account SID, a From number and the numbers to text. Use a Twilio **API Key** (SID starting with `SK`, plus its secret) rather than your Auth Token: you can delete a key without affecting anything else. The Auth Token still works if you leave the API Key SID blank.

## Update

Paste the new code over the existing entry in **Apps Code** and save (don't add it as a new app). Then open the installed app and click **Done**.

## Version history

- **1.2.0** (2027-01-01): Fixes: **Stop simulation now** stays stopped for the rest of that session; the daily plan no longer adds a second copy of a planned session; alerts and welcome lights follow the date range; one failing welcome light no longer stops the rest; tapping Done no longer cancels text retries or the staggered lights-out. Adds a wait before going active, Twilio API Key support, settings checks, masked phone numbers and Hubitat Package Manager support
- **1.1.0** (2026-12-27): Fixes: a missed lights-out no longer blocks later sessions, and sessions recover after a hub restart; lights no longer go off on someone who arrives during the staggered lights-out; welcome lights stay on when they're also simulated lights; lights switched at the same moment are all tracked; turning the app off also stops alerts and welcome lights; Start now without a lights-out time logs a warning instead of an error. Adds retry of failed texts, dark mode colors and `importUrl`
- **1.0.0** (2026-12-19): Initial release

Older versions are in [`archive/`](archive).

## License

Apache License, Version 2.0. See [`LICENSE`](LICENSE).
