// Private build only: replaces wearable/src/common/channel.js and needs `system.interconnect`
// in the manifest. Same call as live.ux. Not built in CI.
import interconnect from '@system.interconnect'

export function openChannel() {
  try {
    return interconnect.instance()
  } catch (error) {
    return null
  }
}
