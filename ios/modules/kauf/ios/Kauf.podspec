Pod::Spec.new do |s|
  s.name           = 'Kauf'
  s.version        = '1.0.0'
  s.summary        = 'Nullhundert Pro kaufen'
  s.description    = 'Einmalkauf und Abo über StoreKit 2'
  s.license        = 'UNLICENSED'
  s.author         = 'Nullhundert'
  s.homepage       = 'https://github.com/simonf20/nullhundert'
  s.platforms      = { :ios => '16.4' }
  s.swift_version  = '5.9'
  s.source         = { git: 'https://github.com/simonf20/nullhundert.git' }
  s.static_framework = true

  s.dependency 'ExpoModulesCore'

  s.source_files = '**/*.swift'
  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES'
  }
end
