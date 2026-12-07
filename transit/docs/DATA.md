# What datapacks can change

Transit keeps its numbers and lists in data. Each value ships as a default and a datapack or KubeJS script can change it.

| Table | Path in a datapack | What it holds |
| --- | --- | --- |
| Tube Drive tuning | `fieldframe/tuning/*.json`, module `fieldframe_transit:tube_drive` | charge, RF per trip and per block, speed, longest line, ride cooldown |
| Turning the drive off | `fieldframe/tuning/*.json`, `"disabled": true` | removes the Tube Drive module from chassis |
| No tube travel | tag `fieldframe_transit:no_tube_travel` (`entity_type`, `entity_types` on 1.20.1) | entity types that never ride |
| Recipes | `recipe/` (`recipes/` on 1.20.1) | tube, mouth and drive recipes |

Example: slower drives and a longer wait between rides.

```json
{ "module": "fieldframe_transit:tube_drive", "tunables": { "speed": 0.4, "cooldown": 100 } }
```

Defaults and bounds for every tunable are in the [README](../README.md#data-driven-numbers). Tuning formats are
described in Fieldframe's `docs/configuration.md`.
