# Nur für den Testbau: Das Xcode auf GitHub ist älter als das bei Expo und lehnt eine Stelle in expo-modules-jsi ab
p='node_modules/expo-modules-jsi/apple/Sources/ExpoModulesJSI/Runtime/Values/JavaScriptObject.swift'
s=open(p).read()
for a,b in (('    expo.emplaceUndefined(slot)\n','    expo.emplaceUndefined(slot)\n    let address = UInt(bitPattern: slot)\n'),
            ('try encode(JavaScriptValue.Slot(slot), runtime)','try encode(JavaScriptValue.Slot(UnsafeMutablePointer<facebook.jsi.Value>(bitPattern: address)!), runtime)')):
    assert s.count(a)==1; s=s.replace(a,b)
open(p,'w').write(s)
