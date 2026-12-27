# Vacation Lighting Simulator for Hubitat

A Hubitat Elevation app that makes the house look lived-in while no one is home. It turns a random set of lights on and off through the evening, keeps porch and outdoor lights on, and shuts everything down at a slightly different time each night.

**Current version:** 1.1.0 (2026-12-27)

## Features

- **Runs when you're away:** by hub mode, presence sensors, a "Vacation" switch, or any combination, with an optional date range
- **Evening session** from sunset (with offset) or a set time until lights-out, plus an optional morning session
- **Random behavior:** start and end times, which lights are used, how many are on, and time between changes
- **Steady lights** that stay on for the whole session
- **Staggered lights-out** so everything doesn't go dark at once
- **Welcome lights** when someone arrives after dark
- **Alerts** through Hubitat notification devices and/or Twilio SMS, with custom messages and a daily cap
- **Start now, Stop now and Test notification** buttons

## Install

1. In Hubitat, open **Apps Code**, add a new app, choose **Import** and paste:
   `https://raw.githubusercontent.com/rdrivas43/Hubitat-Vacation-Lighting-Simulator/main/Vacation_Lighting_Simulator.groovy`
2. Save, then go to **Apps > Add User App > Vacation Lighting Simulator**.
3. Set **When to run**, **Lights** and **Schedule & randomization** (a lights-out time is required), then click **Done**.
4. Use **Start simulation now** to try it.

## Update

Paste the new code over the existing entry in **Apps Code** and save (don't add it as a new app). Then open the installed app and click **Done**.

## Version history

- **1.1.0** (2026-12-27): Fixes: a missed lights-out no longer blocks later sessions, and sessions recover after a hub restart; lights no longer go off on someone who arrives during the staggered lights-out; welcome lights stay on when they're also simulated lights; lights switched at the same moment are all tracked; turning the app off also stops alerts and welcome lights; Start now without a lights-out time logs a warning instead of an error. Adds retry of failed texts, dark mode colors and `importUrl`
- **1.0.0** (2026-12-19): Initial release

Older versions are in [`archive/`](archive).

## License

Apache License, Version 2.0
