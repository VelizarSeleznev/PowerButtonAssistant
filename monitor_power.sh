#!/system/bin/sh
# Monitor /dev/input/event0 for power button events on Pixel 10 Pro XL

getevent /dev/input/event0 | while read line; do
    # getevent prints hex codes like: "/dev/input/event0: 0001 0074 00000001"
    if echo "$line" | grep -q "0001 0074 00000001"; then
        # Power button press (KEY_POWER EV_KEY DOWN)
        am broadcast -a com.example.powerbuttonassistant.POWER_DOWN > /dev/null &
    elif echo "$line" | grep -q "0001 0074 00000000"; then
        # Power button release (KEY_POWER EV_KEY UP)
        am broadcast -a com.example.powerbuttonassistant.POWER_UP > /dev/null &
    fi
done
