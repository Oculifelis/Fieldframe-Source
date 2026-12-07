ServerEvents.recipes(event => {
  event.remove({ id: 'fieldframe_transit:transit_tube' })
  event.shapeless('2x fieldframe_transit:transit_tube', ['minecraft:glass']).id('kubejs:transit_tube_test')
})
ServerEvents.tags('item', event => {
  event.add('kubejs:transit_test', 'fieldframe_transit:transit_tube')
})
FieldframeEvents.tuning(event => {
  event.tune('fieldframe_transit:tube_drive', 'rf_per_trip', 500)
})
