set -e
export DEVELOPER_DIR=$(ls -d /Applications/Xcode_26*.app | sort -V | tail -1)/Contents/Developer
xcrun simctl list runtimes; xcrun simctl list devices available | grep -i watch | head -20
python3 - <<'P'
p='ios/targets/uhr/Phone.swift'; s=open(p).read()
s=s.replace("    WCSession.default.activate()\n  }","    WCSession.default.activate()\n    let step = ProcessInfo.processInfo.environment[\"SCHRITT\"] ?? \"0\"\n    if step != \"0\" {\n      take([\"mode\": step == \"1\" ? \"ready\" : \"running\", \"title\": step == \"1\" ? \"Bereit\" : \"Messung läuft\", \"value\": \"4,03\", \"unit\": \"s\", \"label\": \"0-100 km/h\", \"detail\": \"Losfahren startet die Zeit\", \"on\": true, \"button\": \"Beenden\", \"goals\": [\"0-50 km/h\", \"0-100 km/h\", \"80-120 km/h\"], \"goal\": 1])\n      take([\"speed\": step == \"1\" ? \"0\" : \"74\", \"speedUnit\": \"km/h\", \"seconds\": step == \"1\" ? \"\" : \"2,4 s\", \"forces\": step == \"1\" ? \"\" : \"Längs 0,82 g, quer 0,04 g\", \"dots\": \"1,1,0\", \"dotNames\": \"GPS,Kalib.,OBD\", \"pushText\": step == \"1\" ? \"\" : \"0,82\", \"push\": step == \"1\" ? \"\" : \"0.04,0.82\", \"reach\": step == \"1\" ? \"\" : \"-0.66,-0.30;-0.45,-0.62;-0.20,-0.90;0.03,-0.98;0.28,-0.84;0.50,-0.55;0.68,-0.25;0.70,0.08;0.52,0.42;0.30,0.70;0.05,0.86;-0.12,0.80;-0.30,0.66;-0.50,0.40;-0.62,0.05\", \"spots\": step == \"1\" ? \"\" : \"-0.66,-0.30;-0.45,-0.62;-0.20,-0.90;0.03,-0.98;0.28,-0.84;0.50,-0.55;0.68,-0.25;0.70,0.08;0.52,0.42;0.30,0.70;0.05,0.86;-0.12,0.80;-0.30,0.66;-0.50,0.40;-0.62,0.05\", \"peaks\": step == \"1\" ? \"–;–;–;–\" : \"0,98;0,70;0,62;0,86\"])\n    }\n  }",1)
open(p,'w').write(s)
p='ios/targets/uhr/index.swift'; s=open(p).read()
s=s.replace("      TabView {\n        MeasureView(phone: phone)\n","      TabView(selection: .constant(Int(ProcessInfo.processInfo.environment[\"SEITE\"] ?? \"0\")!)) {\n        MeasureView(phone: phone).tag(0)\n").replace("ForceView(phone: phone)","ForceView(phone: phone).tag(1)").replace("GoalView(phone: phone) }","GoalView(phone: phone).tag(2) }")
open(p,'w').write(s)
P
mkdir -p /tmp/U.app
xcrun -sdk watchsimulator swiftc -parse-as-library -O -target arm64-apple-watchos10.0-simulator ios/targets/uhr/*.swift -o /tmp/U.app/U
cat > /tmp/U.app/Info.plist <<'P'
<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd"><plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>de.test.uhr</string><key>CFBundleExecutable</key><string>U</string><key>CFBundleName</key><string>U</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleShortVersionString</key><string>1.0</string><key>CFBundleVersion</key><string>1</string><key>MinimumOSVersion</key><string>10.0</string><key>WKApplication</key><true/><key>WKWatchOnly</key><true/><key>UIDeviceFamily</key><array><integer>4</integer></array><key>CFBundleSupportedPlatforms</key><array><string>WatchSimulator</string></array></dict></plist>
P
codesign -f -s - /tmp/U.app
cat > /tmp/b.swift <<'P'
import AppKit
func w(_ s: String, _ size: CGFloat, _ f: NSFont.Weight) -> Int { Int(NSAttributedString(string: s, attributes: [.font: NSFont.systemFont(ofSize: size, weight: f)]).size().width.rounded()) }
for s in ["3,4 s, 41 m", "14,6 s, 534 m", "3,4 s, 41 m · 0,82 g", "14,6 s, 534 m · 0,82 g", "12,1 s, 150 km/h · 0,82 g", "Längs 0,82 g, quer 0,04 g", "Bereit für 80-120 km/h", "Losfahren startet die Zeit"] { print("BREITE", s, w(s, 14, .medium)) }
for s in ["74 km/h", "212 km/h", "402 m"] { print("BREITE", s, w(s, 29, .bold)) }
P
swift /tmp/b.swift
set +e
N=$(xcrun simctl list devices available | grep -iE "Watch.*(42mm|41mm|40mm)" | head -1 | grep -oE "[0-9A-F-]{36}"); G=$(xcrun simctl list devices available | grep -iE "Watch.*(46mm|45mm|49mm)" | head -1 | grep -oE "[0-9A-F-]{36}")
for D in $N $G; do
  K=$([ $D = $N ] && echo klein || echo gross); xcrun simctl boot $D; xcrun simctl bootstatus $D; xcrun simctl spawn $D defaults write -g AppleLanguages -array de; xcrun simctl install $D /tmp/U.app
  for x in "0 1" "1 1" "2 1" "2 0"; do set -- $x; xcrun simctl terminate $D de.test.uhr; SIMCTL_CHILD_SCHRITT=$1 SIMCTL_CHILD_SEITE=$2 xcrun simctl launch $D de.test.uhr -AppleLanguages "(de)" -AppleLocale de_DE; sleep 7; xcrun simctl io $D screenshot "$HOME/bilder/$K-$1-$2.png"; done
  xcrun simctl shutdown $D
done
echo FERTIG
