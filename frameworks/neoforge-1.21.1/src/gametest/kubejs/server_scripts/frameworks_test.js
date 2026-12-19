// Test kiln for the pattern GameTests (copied into run/kubejs by -PwithKubeJS runs).
// Two layers of Frame Casing sockets with a crucible behind the controller.
FieldframeFrameworksEvents.multiblocks(event => {
  event.create('fieldframe_frameworks_test:script_kiln')
    .layer('SKS', 'SCS', 'SSS')
    .layer('SSS', 'SSS', 'SSS')
    .socket('S', 'fieldframe_frameworks:frame_casing')
    .role('C', 'crucible')
    .min('C', 1)
    .process('fieldframe_frameworks_test:pressing', { speed: 1, parallel: 1 })
    .storage(2, 1000, 5000)
  event.remove('fieldframe_frameworks_test:never_there')
})
