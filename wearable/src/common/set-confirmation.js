// The UI keeps the displayed exercise and series tied to the revision it asks to confirm.
export function createSetConfirmation(client) {
  let requested = null

  function context(snapshot) {
    const { connection, sid, state } = snapshot
    if (connection !== 'connected' || !sid || !state || state.phase !== 'set' ||
        !state.actions.includes('complete_set') || !Number.isSafeInteger(state.set) ||
        typeof state.exercise !== 'string' || !state.exercise.trim()) return null
    return {
      sid, rev: state.rev, exercise: state.exercise, set: state.set, sets: state.sets ?? null,
    }
  }

  function open() {
    const snapshot = client.snapshot()
    requested = ['pending', 'accepted'].includes(snapshot.commandStatus) ? null : context(snapshot)
    if (!requested) return null
    const { exercise, set, sets } = requested
    return { exercise, set, sets }
  }

  function cancel() {
    requested = null
  }

  function confirm() {
    const shown = requested
    requested = null
    if (!shown) return 'not_open'

    const current = context(client.snapshot())
    if (!current || current.sid !== shown.sid || current.rev !== shown.rev ||
        current.exercise !== shown.exercise || current.set !== shown.set || current.sets !== shown.sets) {
      return 'stale'
    }
    return client.command('complete_set') ? 'sent' : 'blocked'
  }

  return { open, cancel, confirm }
}
