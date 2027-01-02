set -e
ls -d /Applications/Xcode*.app; export DEVELOPER_DIR=$(ls -d /Applications/Xcode_26*.app | sort -V | tail -1)/Contents/Developer
echo "SCHRITT Xcode $DEVELOPER_DIR"; xcodebuild -version; xcrun simctl list runtimes
cd ios
echo "SCHRITT npm"; npm ci --no-audit --no-fund
sed -i '' 's/if activityFamily == .small, let/if let/' node_modules/expo-widgets/ios/Widgets/LiveActivityBanner.swift; grep -n bannerSmall node_modules/expo-widgets/ios/Widgets/LiveActivityBanner.swift
node ../test/auto.mjs; python3 ../test/xcode.py
echo "SCHRITT prebuild"; npx expo prebuild -p ios --no-install
cat ios/Nullhundert/Images.xcassets/AppIcon.appiconset/Contents.json | sed "s/^/SCHRITT Symbol /"
cat ios/Nullhundert/Info.plist | grep -A8 -E "UIBackgroundModes|Bluetooth" || true
cd ios; echo "SCHRITT pods"; pod install
echo "SCHRITT xcodebuild"
xcodebuild -workspace Nullhundert.xcworkspace -scheme Nullhundert -configuration Release -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/dd ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=YES CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual DEVELOPMENT_TEAM= PROVISIONING_PROFILE_SPECIFIER= COMPILER_INDEX_STORE_ENABLE=NO -quiet
APP=$(find /tmp/dd/Build/Products -maxdepth 2 -name 'Nullhundert.app' | head -1); echo "SCHRITT App $APP"
DEV=$(xcrun simctl list devices available | grep -E "iPhone 17 \(|iPhone 17 Pro \(|iPhone 16 \(" | head -1 | grep -oE "[0-9A-F-]{36}"); echo "SCHRITT Gerät $DEV"
xcrun simctl boot $DEV; xcrun simctl bootstatus $DEV
xcrun simctl install $DEV "$APP"
xcrun simctl privacy $DEV grant location-always de.nullhundert.app; xcrun simctl privacy $DEV grant motion de.nullhundert.app || true
xcrun simctl location $DEV start --speed=15 --interval=1 48.76,11.42 48.86,11.42 48.96,11.42 || true
set +e
xcrun simctl launch $DEV de.nullhundert.app -AppleLanguages "(de)" -AppleLocale de_DE
(xcrun simctl io $DEV recordVideo --codec h264 -f "$HOME/bilder/film.mp4" & P=$!; sleep 260; kill -INT $P; wait $P)
set -e
xcrun simctl terminate $DEV de.nullhundert.app || true; sleep 4; xcrun simctl io $DEV screenshot "$HOME/bilder/home_hell.png" || true; xcrun simctl ui $DEV appearance dark || true; sleep 5; xcrun simctl io $DEV screenshot "$HOME/bilder/home_dunkel.png" || true
set +e
ls "$(xcrun simctl get_app_container $DEV de.nullhundert.app data)/Library/Caches" || true; cp "$(xcrun simctl get_app_container $DEV de.nullhundert.app data)"/Library/Caches/nullhundert_* "$HOME/bilder/" || true
xcrun simctl spawn $DEV log show --last 20m --predicate 'process CONTAINS "ullhundert" OR process CONTAINS "ExpoWidgets"' --style compact | grep -iE "ExpoWidgets|RCTFatal|JavaScript|Unhandled|terminat|ReferenceError|TypeError" | head -60 || true
cp ~/Library/Logs/DiagnosticReports/Nullhundert* "$HOME/bilder/" 2>/dev/null || true
echo "SCHRITT fertig"
