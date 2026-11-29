# Pod recovery

For a pod v2 that no phone can see. Since firmware 0.3.3 you should never need this: put the pod on the charger
(after 5 s off it, with no app connected) and it restarts with one buzz, and it restarts itself after 3 hours
without the app. These scripts are for when that isn't enough, or the pod runs older firmware.

Background: [docs/INCIDENT_2026-11-29.md](../../docs/INCIDENT_2026-11-29.md).

## What you need

- A Raspberry Pi Pico running [debugprobe](https://github.com/raspberrypi/debugprobe) (`../xiao/` has the setup
  scripts): GP2 is SWCLK, GP3 is SWDIO.
- `pip install pyocd` on the laptop.

## The pads

On the pod's underside, in a row between one gold charging contact and the end of the pod (1.5 mm apart):

| Pad | Signal | Pico |
|---|---|---|
| nearest the end of the pod | IO (SWDIO) | GP3 |
| middle | CK (SWCLK) | GP2 |
| nearest the gold contact | G (GND) | GND |

Left and right flip with the pod's orientation, so go by the gold contact, not by "left".

**No usable G pad?** Put the pod on its charger, with the charger plugged into the *same laptop* as the Pico. The
pod's ground then reaches the laptop's through one diode of the charging bridge (about 0.3 V off, which SWD
doesn't mind), and only IO and CK need wires. That's how the pod came back on 29 Nov.

## restart-pod.bat (wires held by hand)

Runs `fast_restart.py`: about ten SWD transfers per attempt, ~30 attempts a second, logging to `fast-log.txt`.
Hold the wires on until it beeps. The first time it reaches the chip it also reports whether the firmware is still
in flash. A restart doesn't touch the firmware; the pod then advertises and takes updates over Bluetooth as usual.

How to read `fast-log.txt`:

- `No ACK` everywhere: the wires aren't touching (or the ground is missing).
- `Unexpected ACK '0'` on every try: the data line is held at 0 V, which usually means **the pod has no power**
  (an unpowered chip clamps its pins to ground). Charge it.
- `FAULT ACK`, `Unexpected ACK` now and then: the chip is answering but the contact is noisy. Keep holding.

## flash-full.bat (wires soldered)

Erases the nRF52840 and writes `liftpod-v2-full.hex` (MCUboot + app, from the `pod-fw-latest` release). Needs about
20 s of unbroken contact, so solder the wires. Recordings in the external flash are not touched.

## Two things to know

- **Debug mode drains the battery.** Once a debugger has talked to the chip, it stays in debug interface mode, at
  many times its sleep current, until it loses power completely. A restart doesn't clear it. After using these
  scripts, let the pod run flat once and recharge it.
- **Never let pyocd auto-unlock.** If it misreads the chip as locked (easy over a bad contact) it mass-erases it.
  `fast_restart.py` never initialises the target, and the scripts pass `-O auto_unlock=false` everywhere except
  `flash-full.bat`, which erases on purpose.
