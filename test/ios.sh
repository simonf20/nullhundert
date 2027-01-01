set -e
ls -d /Applications/Xcode*.app; export DEVELOPER_DIR=$(ls -d /Applications/Xcode_26*.app | sort -V | tail -1)/Contents/Developer
echo "SCHRITT Xcode $DEVELOPER_DIR"; xcodebuild -version; xcrun simctl list runtimes
cd ios
echo "SCHRITT npm"; npm ci --no-audit --no-fund
sed -i '' 's/if activityFamily == .small, let/if let/' node_modules/expo-widgets/ios/Widgets/LiveActivityBanner.swift; grep -n bannerSmall node_modules/expo-widgets/ios/Widgets/LiveActivityBanner.swift
node ../test/auto.mjs; python3 ../test/xcode.py
echo "SCHRITT prebuild"; npx expo prebuild -p ios --no-install
cat ios/Nullhundert/Info.plist | grep -A8 -E "UIBackgroundModes|Bluetooth" || true
cd ios; echo "SCHRITT pods"; pod install
echo "SCHRITT xcodebuild"
xcodebuild -workspace Nullhundert.xcworkspace -scheme Nullhundert -configuration Release -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/dd ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO COMPILER_INDEX_STORE_ENABLE=NO -quiet
APP=$(find /tmp/dd/Build/Products -maxdepth 2 -name 'Nullhundert.app' | head -1); echo "SCHRITT App $APP"
(set +e
W=$(find /tmp/dd/Build/Products -maxdepth 2 -name 'uhr.app' | head -1); echo "SCHRITT Uhr $W"
WD=$(xcrun simctl list devices available | grep -E "Apple Watch" | head -1 | grep -oE "[0-9A-F-]{36}")
xcrun simctl list devices available | grep "Apple Watch" | head -3
xcrun simctl boot $WD; xcrun simctl bootstatus $WD; xcrun simctl install $WD "$W"; xcrun simctl launch $WD de.nullhundert.app.watchkitapp
for i in 1 2 3 4 5 6 7 8; do sleep 4.5; xcrun simctl io $WD screenshot "$HOME/bilder/uhr$i.png"; done; xcrun simctl shutdown $WD) || true
DEV=$(xcrun simctl list devices available | grep -E "iPhone 17 \(|iPhone 17 Pro \(|iPhone 16 \(" | head -1 | grep -oE "[0-9A-F-]{36}"); echo "SCHRITT Gerät $DEV"
xcrun simctl boot $DEV; xcrun simctl bootstatus $DEV
xcrun simctl install $DEV "$APP"
xcrun simctl privacy $DEV grant location-always de.nullhundert.app; xcrun simctl privacy $DEV grant motion de.nullhundert.app || true
xcrun simctl location $DEV start --speed=15 --interval=1 48.76,11.42 48.86,11.42 48.96,11.42 || true
set +e
open -a "$DEVELOPER_DIR/Applications/Simulator.app" --args -CurrentDeviceUDID $DEV; sleep 25
osascript -e 'tell application "Simulator" to activate' -e 'delay 2' -e 'tell application "System Events" to tell process "Simulator" to get name of every menu bar item of menu bar 1'; echo "SCHRITT Menue $?"
osascript -e 'tell application "System Events" to tell process "Simulator" to get name of every menu item of menu 1 of menu item "External Displays" of menu 1 of menu bar item "I/O" of menu bar 1'; echo "SCHRITT Liste $?"
osascript -e 'tell application "System Events" to tell process "Simulator" to click menu item "CarPlay" of menu 1 of menu item "External Displays" of menu 1 of menu bar item "I/O" of menu bar 1'; echo "SCHRITT CarPlay $?"
sleep 15; xcrun simctl io $DEV enumerate | grep -iE "display|class|screen" | head -60
xcrun simctl launch $DEV de.nullhundert.app -AppleLanguages "(de)" -AppleLocale de_DE
cat > /tmp/klick.swift <<'K'
import CoreGraphics
import Foundation
let p = CGPoint(x: Double(CommandLine.arguments[1])!, y: Double(CommandLine.arguments[2])!)
for t in [CGEventType.mouseMoved, .leftMouseDown, .leftMouseUp] { CGEvent(mouseEventSource: nil, mouseType: t, mouseCursorPosition: p, mouseButton: .left)?.post(tap: .cghidEventTap); usleep(150000) }
K
swiftc -o /tmp/klick /tmp/klick.swift; echo "SCHRITT Klick $?"
cat > /tmp/zieh.swift <<'K'
import CoreGraphics
import Foundation
let a = CommandLine.arguments.dropFirst().map { Double($0)! }
func post(_ t: CGEventType, _ x: Double, _ y: Double) { let e = CGEvent(mouseEventSource: CGEventSource(stateID: .hidSystemState), mouseType: t, mouseCursorPosition: CGPoint(x: x, y: y), mouseButton: .left); e?.setIntegerValueField(.mouseEventClickState, value: 1); e?.post(tap: .cghidEventTap) }
post(.mouseMoved, a[0], a[1]); usleep(300000); post(.leftMouseDown, a[0], a[1]); usleep(120000)
for i in 1...20 { post(.leftMouseDragged, a[0] + (a[2] - a[0]) * Double(i) / 20, a[1] + (a[3] - a[1]) * Double(i) / 20); usleep(15000) }
post(.leftMouseUp, a[2], a[3]); usleep(200000)
K
swiftc -o /tmp/zieh /tmp/zieh.swift; echo "SCHRITT Zieh $?"
(xcrun simctl io $DEV recordVideo --codec h264 -f "$HOME/bilder/status.mp4" & P=$!; sleep 32; kill -INT $P; wait $P)
osascript -e 'tell application "Simulator" to activate' -e 'tell application "System Events" to tell process "Simulator" to get entire contents of window 1' 2>&1 | tr ',' '\n' | head -80 | sed 's/^/AX /'
K() { xcrun simctl io $DEV screenshot --display=external "$HOME/bilder/car$1.png"; }
K a0; /tmp/zieh 444 333 444 333; sleep 3; K a1
/tmp/zieh 520 300 780 300; sleep 3; K a2
/tmp/zieh 444 333 445 333; sleep 3; K a3
for n in "iPhone 17 Pro – CarPlay"; do osascript -e "tell application \"System Events\" to tell process \"Simulator\" to perform action \"AXRaise\" of window \"$n\""; echo "SCHRITT Fenster $?"; done
/tmp/zieh 444 333 444 333; sleep 3; K a4; /tmp/zieh 766 170 766 170; sleep 3; K a5; /tmp/zieh 444 333 444 333; sleep 3; K a6; screencapture -x "$HOME/bilder/maca6.png"
for i in $(seq 1 30); do K b$(printf %02d $i); sleep 4; done
osascript -e 'tell application "System Events" to tell process "Simulator" to click menu item "Lock" of menu "Device" of menu bar 1'; echo "SCHRITT Sperre $?"; sleep 3
osascript -e 'tell application "System Events" to tell process "Simulator" to click menu item "Home" of menu "Device" of menu bar 1'; echo "SCHRITT Home $?"; sleep 2
for i in $(seq 1 24); do xcrun simctl io $DEV screenshot "$HOME/bilder/lock$(printf %02d $i).png"; sleep 5; [ $((i%4)) = 0 ] && osascript -e 'tell application "System Events" to tell process "Simulator" to click menu item "Home" of menu "Device" of menu bar 1'; done
set -e
ls "$(xcrun simctl get_app_container $DEV de.nullhundert.app data)/Library/Caches" || true; cp "$(xcrun simctl get_app_container $DEV de.nullhundert.app data)"/Library/Caches/nullhundert_* "$HOME/bilder/" || true
xcrun simctl spawn $DEV log show --last 20m --predicate 'process == "Nullhundert"' --style compact | grep -iE "RCTFatal|JavaScript|Unhandled|terminat|ReferenceError|TypeError" | head -60 || true
cp ~/Library/Logs/DiagnosticReports/Nullhundert* "$HOME/bilder/" 2>/dev/null || true
echo "SCHRITT fertig"
