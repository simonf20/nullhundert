/** App für die Apple Watch. Sie zeigt und steuert, gemessen wird auf dem iPhone. */
module.exports = {
  type: 'watch',
  name: 'uhr',
  displayName: 'Nullhundert',
  bundleIdentifier: '.watchkitapp',
  deploymentTarget: '10.0',
  icon: '../../icon.png',
  colors: { $accent: '#0060DF' },
  frameworks: ['SwiftUI', 'WatchConnectivity'],
};
