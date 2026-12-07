# Transit on NeoForge 26.2 and 26.3

The two new platform trees start from the clean, committed 26.1.2 edition on master. They retain its content, numbers, original assets, recipes, tube curve geometry, drive costs and trip logic. Uncommitted main-checkout client and build edits are excluded.

Transit remains 0.2.1. Required inputs are matching Fieldframe 0.3.7, Fundamentum 1.30.0, Metallurgy 1.4.4 and Curios 16.0.0+26.2 or 17.0.0+26.3. Publish the matching Fieldframe edition before building Transit. Use metallurgy_dir to select the matching dev dependency folder.

Build and GameTest verification passed on both editions: 124 required GameTests on 26.2 and 126 on 26.3 (2026-11-15, after the cooldown and no_tube_travel tag port), with all three existing TripCost unit tests passing on each. Each total includes the matching Fieldframe tests and all ten Transit tests. No client test, install, upload or master merge has been performed.

The 26.x clients use the HUD/screen manager, current light-coordinate helper and EntityTypes registry. The 26.3 layer maps the former server configuration scope to SYNCED and the piston-blocking reaction to IMMOVEABLE; the view-blocking predicate includes its near-plane box. These are API adaptations; tube geometry, travel rules and costs retain their native values.

The 26.3 passenger exit preserves the native velocity synchronization through Entity.syncVelocity, the field used by that edition's markHurt implementation. The shared resource tree and native Transit platform sources remain unchanged.
