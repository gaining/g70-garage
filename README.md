# G70 Garage

**Your Genesis already knows how it's feeling. Now it can tell you.**

G70 Garage puts live gauges, plain-language trouble codes, warnings, maintenance reminders and drive logs on your car's own screen. No phone mount or subscription, and no adapter needed for the basics.

![Live gauges](docs/gauges.png)

It is a package for [NEMESIS](https://github.com/xwtk/hmg_nemesis), the root interface and package manager for Hyundai, Kia and Genesis Gen5W head units.

> **Use at your own risk.** This is for a rooted head unit and has been tested on one car. Only set it up while parked, and keep your eyes on the road. It is not affiliated with Genesis, Hyundai or Kia.

## What you get

- **Live gauges:** engine speed, road speed, oil and coolant temperature, with peaks.
- **Power page:** estimated wheel horsepower. With an adapter, also boost, torque, fuel trims and misfires per cylinder.
- **Warnings over any app:** overheating, revving on cold oil, low brake fluid, tire pressure and more.
- **Trouble codes in plain words:** what the code means and what to check first. The app picks up the check the car runs by itself when the engine starts.
- **Car, maintenance and drives:** battery, fluids and tires, reminders by distance and date, and a summary of each drive.
- **Logs every drive:** kept for 7 days, then deleted. Save them all to a USB drive with one button.
- **Ask an AI:** scan a code with your phone, copy the report and paste it into any AI app.
- **Light and dark:** follows the head unit, in the style of the NEMESIS app.

![Boost and estimated wheel horsepower](docs/power.png)
![Help and logs](docs/help.png)

Screenshots use simulated data.

## With and without an adapter

| | Head unit only | With an ELM327 type Bluetooth adapter |
|---|---|---|
| Engine speed, road speed, oil, coolant | Yes | Yes |
| Estimated wheel horsepower | Yes, from how fast the car gains speed | Yes, from engine torque |
| Trouble codes, warnings, maintenance, drives, logs | Yes | Yes |
| Boost, fuel trims, misfires, catalyst temperature | No | Yes |

## Compatibility

| | |
|---|---|
| Tested on | 2022 Genesis G70 3.3T, Canadian firmware `IKFL.CAN.0000.V015.012.260507` |
| NEMESIS | Tested with 1.17.4 |
| Screen | 1920x720 |

NEMESIS lets you install it on other Gen5W cars, but nobody has tested that yet.

## Using it

1. Download `trouble-codes-<version>.zip` from [Releases](https://github.com/gaining/g70-garage/releases) and install it with NEMESIS while parked.
2. Open **G70 Garage**. The gauges come alive when the engine runs.
3. Have an adapter? Choose it on the **Car** page. Don't pair it in the head unit's own Bluetooth settings.

## Good to know

- **It only reads.** It never clears codes or changes anything in the car.
- **Horsepower is an estimate,** not a dyno result. Hills, wind and weight change it.
- **No code found does not mean nothing is wrong.** Airbags are not part of the check, and a warning light on the dash always counts.
- **Finding an adapter** by searching did not finish on the test car. This is a known problem.
- **An AI can be wrong.** Ask a mechanic before buying expensive parts.

## Privacy

Everything stays on the head unit unless you save or send it. Reports leave out the VIN, location and phone details. The internet permission is only for the page your phone opens over local Wi-Fi: it has a random address and only works while the send screen is open.

The background services run as root, because the head unit only gives its readings to root and the system.

## Building

You need Linux, a JDK, Python 3 with Pillow, and the Android SDK with platform 35 and build-tools 35.0.1.

```sh
bash build.sh
bash test/run.sh
```

The package is written to `dist/`. The first build creates a signing key in `keystore/`. Keep it private and back it up: Android only accepts an update signed with the same key, so uninstall a release before installing your own build. Set `OBD_KS_PASS` before the first build to choose your own password.

## License

[MIT](LICENSE)
