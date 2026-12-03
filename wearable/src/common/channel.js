// How the page reaches the phone. This public build declares no communication feature, so there
// is no channel and the page says "Sin canal". A private build replaces only this file with
// poc/notify-hevy/vela/channel.js and adds `system.interconnect` to its manifest (ADR-0002).
export function openChannel() {
  return null
}
