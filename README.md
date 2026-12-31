# G70 Garage

**Your car has the data. Your AI has the answers. Now they can talk.**

G70 Garage logs your drives, reads the car's trouble codes and turns them into a report you can paste into any AI app to find out what might be wrong. It also puts live gauges, warnings and maintenance reminders on the car's own screen.

![Help and logs](docs/help.png)

It is a package for [NEMESIS](https://github.com/xwtk/hmg_nemesis), the root interface and package manager for Hyundai, Kia and Genesis Gen5W head units.

> **Use at your own risk.** This is for a rooted head unit and has been tested on one car. Only set it up while parked, and keep your eyes on the road. It is not affiliated with Genesis, Hyundai or Kia.

## Get help from an AI

1. **Drive.** Every drive is logged by itself. If something feels wrong, choose the problem on the **Help** page, start a recording and tap **It just happened** when you feel it, if it is safe.
2. **Scan.** Tap **Send to AI** next to a log and point your phone's camera at the code. The phone must be on the same Wi-Fi as the car, or the car on the phone's hotspot.
3. **Paste.** Add what you noticed, copy the report and paste it into ChatGPT, Claude, Gemini, Copilot or another AI app.

The report contains:

- trouble codes with their meaning, and codes from earlier checks
- the readings from the drive, and the moments you marked
- warnings the app gave
- with an adapter: boost, fuel trims and misfires per cylinder

It also asks the AI to use plain words, put the likeliest cause first, show which numbers support it, suggest free or cheap checks before new parts, and say if the car is not safe to drive.

An AI can be wrong. Ask a mechanic before paying for expensive repairs.

## What else you get

- **Live gauges:** engine speed, road speed, oil and coolant temperature, with peaks. Also the gear, estimated from engine and road speed (8-speed G70 3.3T only).
- **Power page:** estimated horsepower at the wheels and at the crank, and torque in Nm or lb-ft. With an adapter, also boost, fuel trims and misfires per cylinder.
- **Warnings over any app:** overheating, revving on cold oil, low brake fluid, tire pressure and more.
- **Trouble codes in plain words:** what the code means and what to check first, written for the G70 and mainly the 3.3T: which cylinders are in which bank, Genesis's own service intervals, and the recall for the left turbo's oil pipe. The app picks up the check the car runs by itself when the engine starts, and keeps earlier checks on the same page.
- **Car, maintenance and drives:** battery, fluids and tires, reminders by distance and date that start from Genesis's schedule for the 3.3T, and a summary of each drive. The last oil change is read from the car's own service record (cars set to km).
- **Logs every drive:** kept for 7 days, then deleted. Save them all to a USB drive with one button.
- **Metric or imperial:** one switch in Settings changes everything on screen: speed, temperatures, distances, torque and warnings.
- **Light and dark:** pick one in Settings, or leave it on automatic: dark in the evening or when the head unit says night.

![Trouble codes with advice for the G70](docs/codes.png)
![Live gauges](docs/gauges.png)
![Boost, estimated horsepower and torque](docs/power.png)
![Maintenance, with the oil change read from the car](docs/maintenance.png)

Screenshots use simulated data and made-up codes.

## With and without an adapter

| | Head unit only | With an ELM327 type Bluetooth adapter |
|---|---|---|
| Engine speed, road speed, oil, coolant | Yes | Yes |
| Estimated wheel and crank horsepower, torque | Yes, from how fast the car gains speed | Yes, from engine torque |
| Trouble codes, warnings, maintenance, drives, logs | Yes | Yes |
| Boost, fuel trims, misfires, catalyst temperature | No | Yes |

## How horsepower is calculated

The app has no dyno. It uses one of two methods, depending on whether an adapter is connected.

### Without an adapter: from how fast the car gains speed

Pushing a car forward takes a certain force. The app adds up three forces and multiplies them by the speed:

```text
force to speed up   = weight × 1.05 × acceleration
rolling resistance  = weight × 9.81 × 0.012
air drag            = 0.5 × 1.2 × 0.65 × speed²

wheel hp = (speed up + rolling + air drag) × speed ÷ 745.7
```

Weight is in kg, speed in m/s (km/h ÷ 3.6), acceleration in m/s² and force in newtons.

| Value | What it is | Where it comes from |
|---|---|---|
| speed | Road speed | Read from the car |
| acceleration | How quickly the speed rises | Best-fit line through the last 2 seconds of speed readings |
| weight | 1,900 kg (4,189 lb) | Assumed: a G70 3.3T AWD with a driver and some fuel. Change it on the Power page |
| 1.05 | Extra 5% for spinning wheels and shafts | Assumed |
| 0.012 | Rolling resistance of the tires | Typical value |
| 1.2 | Air density in kg/m³ | Typical value; cold air is denser |
| 0.65 | Drag area in m² (drag coefficient × frontal area) | Typical value for a car this size, not a Genesis figure |
| 745.7 | Watts in one horsepower | Fixed |

**Example:** at 100 km/h (27.8 m/s), gaining 4 m/s every second:

```text
speed up    1,900 × 1.05 × 4            = 7,980 N
rolling     1,900 × 9.81 × 0.012        =   224 N
air drag    0.5 × 1.2 × 0.65 × 27.8²    =   301 N

wheel hp    8,505 × 27.8 ÷ 745.7        = about 317
```

It shows 0 while you hold a steady speed or slow down, and nothing while you brake. It cannot see hills or wind: uphill reads low, downhill reads high.

### With an adapter: from the engine's own torque

The engine computer reports its own estimate of how much torque it makes. The app reads four standard OBD-II values:

| Value | OBD-II request |
|---|---|
| actual torque, in % | `01 62` |
| friction torque, in % | `01 8E` |
| reference torque, in Nm | `01 63` |
| engine speed, in RPM | `01 0C` |

```text
torque (Nm) = (actual % − friction %) × reference ÷ 100
crank hp    = torque × RPM ÷ 7,120.9
wheel hp    = crank hp × 0.85
```

7,120.9 turns Nm × RPM into horsepower. **Example** with made-up readings of 95% actual, 8% friction, 500 Nm reference and 5,500 RPM:

```text
torque      (95 − 8) × 500 ÷ 100        = 435 Nm
crank hp    435 × 5,500 ÷ 7,120.9       = about 336
wheel hp    336 × 0.85                  = about 286
```

Hills and wind don't matter here, but it is only as good as the engine computer's own estimate.

### From wheels to crank

Some power is lost in the transmission and AWD before it reaches the wheels. The app assumes **15%**, a common estimate for an automatic with AWD. It has not been measured on this car.

```text
crank hp    = wheel hp ÷ 0.85
torque (Nm) = crank hp × 7,120.9 ÷ RPM      (without an adapter, above 1,000 RPM)
torque (lb-ft) = torque (Nm) × 0.7376
```

The code is in [`Road.java`](app/src/com/g70/obd/Road.java) and [`Obd.java`](app/src/com/g70/obd/Obd.java).

## Compatibility

| | |
|---|---|
| Tested on | 2022 Genesis G70 3.3T, Canadian firmware `IKFL.CAN.0000.V015.012.260507` |
| NEMESIS | Tested with 1.18.0 |
| Screen | 1920x720 |

It is made for the G70 (model name `ikfl` in NEMESIS). NEMESIS marks it as incompatible on other cars, because the code advice, gear and horsepower are worked out for the G70.

## Using it

1. Download `g70-garage-<version>.zip` from [Releases](https://github.com/gaining/g70-garage/releases) and install it with NEMESIS while parked.
2. Open **G70 Garage**. The gauges come alive when the engine runs.
3. Have an adapter? Choose it on the **Car** page. Don't pair it in the head unit's own Bluetooth settings.

## Good to know

- **It only reads.** It never clears codes or changes anything in the car.
- **Horsepower is an estimate,** not a dyno result. Hills, wind and weight change it. See [how it is calculated](#how-horsepower-is-calculated).
- **No code found does not mean nothing is wrong.** Airbags are not part of the check, and a warning light on the dash always counts.
- **Finding an adapter** by searching did not finish on the test car. This is a known problem.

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
