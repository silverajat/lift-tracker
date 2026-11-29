# Restart a sealed pod v2 over SWD when nothing else can: it isn't advertising, so no phone can reach it.
#
# Written on 29 Nov 2026 for wires held on the 1.5 mm debug pads by hand. pyocd's own `reset` sends
# around a hundred SWD transfers (AP discovery, ROM tables, core setup) and every one has to get through
# a shaky contact; this sends about ten and retries ~30 times a second, so a fraction of a second of
# good contact is enough. It worked on try 2,525.
#
# Before restarting, the first time it reaches the chip it reads two flash words to show whether the
# firmware is still there (pyocd's auto-unlock can mass-erase an nRF52 it misreads as locked).
# Run: py fast_restart.py   (Pico debugprobe on USB; GP2 -> CK, GP3 -> IO, ground -> G or see README)
import sys, time
from pyocd.core.helpers import ConnectHelper
from pyocd.probe.debug_probe import DebugProbe

log = open("fast-log.txt", "a", buffering=1)


def say(s):
    print(s, flush=True)
    log.write(time.strftime("%H:%M:%S ") + s + "\n")


session = ConnectHelper.session_with_chosen_probe(blocking=False, return_first=True, auto_open=False,
                                                  target_override="nrf52840",
                                                  options={"frequency": 100000, "cmsis_dap.deferred_transfers": False})
if session is None:
    say("No Pico found: plug it in and run this again.")
    input()
    sys.exit(1)
session.open(init_board=False)          # open the probe only: no target init, so no auto-unlock
p = session.probe
p.connect(DebugProbe.Protocol.SWD)
p.set_clock(100000)

stage = ""
fw_checked = False


def attempt():
    global stage, fw_checked
    stage = "line reset"
    p.swj_sequence(51, 0xFFFFFFFFFFFFFF)      # line reset
    p.swj_sequence(16, 0xE79E)                # JTAG -> SWD
    p.swj_sequence(51, 0xFFFFFFFFFFFFFF)
    p.swj_sequence(8, 0x00)
    stage = "read id"
    idc = p.read_dp(0x0)                      # IDCODE (0x2ba01477 on the nRF52840)
    if idc in (0, 0xFFFFFFFF):
        raise IOError("no answer")
    stage = "clear errors"
    p.write_dp(0x0, 0x1E)                     # ABORT: clear sticky errors
    stage = "power up"
    p.write_dp(0x4, 0x50000000)               # CDBGPWRUPREQ | CSYSPWRUPREQ
    st = p.read_dp(0x4)
    if (st >> 28) & 0xA != 0xA:
        raise IOError("power-up not acknowledged (0x%08x)" % st)

    stage = "check firmware"
    if not fw_checked:
        # word 0 of flash is MCUboot's stack pointer (0x2000xxxx), 0xFFFFFFFF if erased; 0xC200 is the app's
        p.write_dp(0x8, 0x00000000)           # SELECT: AP 0 (AHB-AP), bank 0
        p.write_ap(0x00, 0x23000002)          # CSW: 32-bit
        p.write_ap(0x04, 0x00000000)          # TAR
        p.read_ap(0x0C)
        w0 = p.read_dp(0xC)                   # RDBUFF
        p.write_ap(0x04, 0x0000C200)
        p.read_ap(0x0C)
        w1 = p.read_dp(0xC)
        state = "FIRMWARE PRESENT" if (w0 >> 24) == 0x20 else ("FLASH IS ERASED" if w0 == 0xFFFFFFFF else "unclear")
        say("CHECK: flash[0]=0x%08x app=0x%08x -> %s" % (w0, w1, state))
        fw_checked = True

    # 1) the CPU's own reset: AIRCR = VECTKEY | SYSRESETREQ through the AHB-AP
    stage = "cpu reset"
    try:
        p.write_dp(0x8, 0x00000000)
        p.write_ap(0x00, 0x23000002)
        p.write_ap(0x04, 0xE000ED0C)
        p.write_ap(0x0C, 0x05FA0004)
        p.read_dp(0xC)
        return idc
    except Exception:
        p.write_dp(0x0, 0x1E)
    # 2) the nRF52's CTRL-AP (AP 1): RESET register at 0x000, 1 then 0
    stage = "ctrl-ap reset"
    p.write_dp(0x8, 0x01000000)
    p.write_ap(0x00, 1)
    p.write_ap(0x00, 0)
    p.read_dp(0xC)
    return idc


tries = good = 0
t0 = time.time()
last = 0
say("Hold the wires on the pads. Trying many times a second...")
while True:
    tries += 1
    try:
        idc = attempt()
        say("DONE on try %d (chip id 0x%08x): the pod restarted. Take the wires off." % (tries, idc))
        print("\a", flush=True)
        break
    except Exception as e:
        msg = str(e)
        if "no answer" not in msg and "No ACK" not in msg:
            good += 1
            log.write(time.strftime("%H:%M:%S ") + "try %d got to '%s': %s\n" % (tries, stage, msg[:120]))
        try:
            p.write_dp(0x0, 0x1E)
        except Exception:
            pass
    if time.time() - last > 2:
        last = time.time()
        say("%d tries, %d reached the chip, %ds" % (tries, good, time.time() - t0))
    time.sleep(0.02)
session.close()
input("Press Enter to close")
