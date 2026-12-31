#!/usr/bin/env bash
# Apply the full Mi Pad (mocha) LineageOS 18.1 retro fantasy forest visual setup:
#  - Zero-height top status bar (NoStatusBar.apk, 0dp RRO overlay)
#  - Full swipe gestures with hidden gesture pill (gestural + nohint)
#  - Pure dark/black theme + forest emerald accent + square retro icons + Victor pack + Noto Serif font
#  - Enchanted forest 1536x2048 pixel-art wallpaper (Home + Lock)
#  - ForestHome launcher (clean wallpaper Home, drag-to-Home favorites, widgets, dynamically centered app menu, 24dp white monochrome bar on Home only)
#  - Snappy 0.5x animations
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
echo "Checking ADB device..."
adb wait-for-device
adb root >/dev/null 2>&1 || true
sleep 2

echo "[1/5] Installing NoStatusBar.apk (0dp status bar overlay)..."
adb shell 'mount -o rw,remount / && mkdir -p /system/product/overlay/NoStatusBar && chmod 755 /system/product/overlay/NoStatusBar'
adb push "$DIR/visuals/apks/NoStatusBar.apk" /system/product/overlay/NoStatusBar/NoStatusBar.apk
adb shell 'chmod 644 /system/product/overlay/NoStatusBar/NoStatusBar.apk && restorecon -R /system/product/overlay/NoStatusBar && sync'

echo "[2/5] Installing ForestHome.apk (custom home screen, widgets & 24dp monochrome bar)..."
adb install -r "$DIR/visuals/apks/ForestHome.apk"
adb shell '
  cmd role add-role-holder android.app.role.HOME com.local.foresthome 2>/dev/null || true
  cmd notification allow_listener com.local.foresthome/com.local.foresthome.NotifCounterService 2>/dev/null || true
  appwidget grantbind --package com.local.foresthome --user 0 2>/dev/null || true
  # Prevent Firefox from hijacking PiP / shrinking unexpectedly when used alongside NewPipe
  appops set org.mozilla.firefox PICTURE_IN_PICTURE ignore 2>/dev/null || true
  settings put system accelerometer_rotation 1
'
if [ -d "$DIR/visuals/apks/webapps" ]; then
  for apk in "$DIR/visuals/apks/webapps/"*.apk; do
    [ -f "$apk" ] && adb install -r "$apk" || true
  done
fi

echo "[3/5] Applying retro fantasy forest theme overlays & swipe gestures..."
adb shell '
  cmd uimode night yes
  cmd overlay enable --user 0 org.lineageos.overlay.customization.blacktheme
  cmd overlay enable --user 0 com.android.theme.color.green
  cmd overlay enable --user 0 com.android.theme.icon.square
  cmd overlay enable --user 0 com.android.theme.font.notoserifsource
  for pkg in android launcher settings systemui themepicker; do
    cmd overlay enable --user 0 "com.android.theme.icon_pack.victor.$pkg" 2>/dev/null || true
  done
  cmd overlay disable --user 0 com.android.internal.systemui.navbar.threebutton 2>/dev/null || true
  cmd overlay disable --user 0 com.android.internal.systemui.navbar.twobutton 2>/dev/null || true
  cmd overlay enable --user 0 com.android.internal.systemui.navbar.gestural
  cmd overlay enable --user 0 org.lineageos.overlay.customization.navbar.nohint
  settings put secure navigation_mode 2
  settings --lineage put system force_show_navbar 1
  settings --lineage put system navigation_bar_hint 0 2>/dev/null || true
  settings put global window_animation_scale 0.5
  settings put global transition_animation_scale 0.5
  settings put global animator_duration_scale 0.5
'

echo "[4/5] Applying enchanted forest wallpaper (1536x2048)..."
adb push "$DIR/visuals/enchanted_forest_wallpaper.png" /sdcard/Pictures/enchanted_forest_wallpaper.png
adb shell '
  cp /sdcard/Pictures/enchanted_forest_wallpaper.png /data/system/users/0/wallpaper
  cp /sdcard/Pictures/enchanted_forest_wallpaper.png /data/system/users/0/wallpaper_orig
  cp /sdcard/Pictures/enchanted_forest_wallpaper.png /data/system/users/0/wallpaper_lock
  cp /sdcard/Pictures/enchanted_forest_wallpaper.png /data/system/users/0/wallpaper_lock_orig
  chown system:system /data/system/users/0/wallpaper /data/system/users/0/wallpaper_orig /data/system/users/0/wallpaper_lock /data/system/users/0/wallpaper_lock_orig
  chmod 600 /data/system/users/0/wallpaper /data/system/users/0/wallpaper_orig /data/system/users/0/wallpaper_lock /data/system/users/0/wallpaper_lock_orig
  restorecon /data/system/users/0/wallpaper /data/system/users/0/wallpaper_orig /data/system/users/0/wallpaper_lock /data/system/users/0/wallpaper_lock_orig
  sync
'

echo "[5/5] Disabling phantom capacitive keys (keeps touchscreen + gestures intact) & restarting UI..."
adb shell '
  mount -o rw,remount /
  if [ -f /system/usr/keylayout/atmel-maxtouch.kl ]; then
    [ -f /system/usr/keylayout/atmel-maxtouch.kl.orig ] || cp /system/usr/keylayout/atmel-maxtouch.kl /system/usr/keylayout/atmel-maxtouch.kl.orig
    sed -i -e "s/^key 102 /# key 102 /" -e "s/^key 139 /# key 139 /" -e "s/^key 158 /# key 158 /" /system/usr/keylayout/atmel-maxtouch.kl
    chmod 644 /system/usr/keylayout/atmel-maxtouch.kl
    restorecon /system/usr/keylayout/atmel-maxtouch.kl
    sync
  fi
  setprop ctl.restart zygote
'
sleep 20
adb wait-for-device
adb shell 'cmd overlay enable --user 0 com.local.overlay.nostatusbar && input keyevent 3'
echo "Done! All custom visuals are enabled."
