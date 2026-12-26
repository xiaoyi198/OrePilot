# OrePilot · Minecraft Forge 1.20.1

[简体中文](../README.md) · [Releases](https://github.com/xiaoyi198/OrePilot/releases/latest) · [MIT license](../LICENSE)

OrePilot is a client-side survival assistant. Give it a material list, check what's already in storage, and send your character to gather the rest. It uses Baritone for movement, follows veins through loaded chunks and returns to registered storage when the backpack fills up.

## Install

1. Use Minecraft Java **1.20.1**, Forge **47.4.10** and Java **17**.
2. Put the [OrePilot JAR](https://github.com/xiaoyi198/OrePilot/releases/download/v0.13.0/orepilot-0.13.0.jar) and [Baritone API Forge 1.10.5](https://github.com/cabaletta/baritone/releases/download/v1.10.5/baritone-api-forge-1.10.5.jar) in your client instance's `mods` folder. Keep one copy of each. Remove older standalone Baritone builds from that instance.
3. Back up your save and configuration. If upgrading from an earlier release, set your home and register your containers again in each world.

Remote servers and worlds opened to LAN require confirmation for the current connection. OrePilot can inspect ore blocks in loaded chunks. Only use it where the server rules explicitly allow this kind of automation.

## Your first trip

Stand at a safe base, press **O** and set your home. Look at an ordinary chest you want OrePilot to use and register it. Bring a suitable pickaxe, food and armor. Select a target, run `/orepilot check`, then press **K** to start, pause or resume. Use `/orepilot stop` to end the run.

| Command | What it does |
| --- | --- |
| `/orepilot demand` | Preview a list from item IDs, tags or localized names |
| `/orepilot collect minecraft:hopper 2` | Gather ingredients for two hoppers, taking backpack contents into account |
| `/orepilot depot scan` | Open registered containers and refresh the inventory index |
| `/orepilot depot sort` | Merge compatible stacks and move related items in batches |
| `/orepilot depot get iron_ingot 128` | Retrieve 128 ordinary iron ingots |
| `/orepilot queue` | Queue jobs or schedule a later start |
| `/orepilot reports` | Inspect recent runs and export CSV reports |
| `/orepilot catalog` | Export acquisition routes for the current pack |

## Expandable storage

Stand at the planned entrance facing the direction of the main aisle. Use `/orepilot depot plan 4 1` to preview four bays per row and one additional row on either side. Open the warehouse screen and check the boundaries before running `/orepilot depot build`.

The first phase takes 74 eligible solid blocks, 15 chests, 3 torches and a crafting table. Each bay adds six double chests with **324 ordinary slots**. Use `/orepilot depot expand left`, `right` or `forward` to choose the next direction. You can also register an existing warehouse. Locked chests, dedicated supply storage and unregistered private containers stay outside sorting.

If a transfer is interrupted, keep your inventory unchanged. Rejoin the same world and dimension, then resume sorting or restart the queue. Review the indicated container if the counts differ.

## Limits and recovery

- General orders gather raw materials. Dedicated routines craft tools, provisions and warehouse supplies. Machine recipes can omit fluids, energy, catalysts or custom item data. Check the estimate against the actual pack.
- Task scheduling requires a running client and world. Restart queues manually after reconnecting. Defending, eating and retreating reduce risk, but your character can still die.
- Back up `config/orepilot-client.toml`, `config/orepilot/` and your save together. A local world's path identifies its storage and queue.
- Run `./gradlew build` with JDK 17, or `gradlew.bat build` on Windows. Use `releaseKit` to create the player ZIP and its SHA-256 manifest.

This is an independent community project. It is not affiliated with Mojang or Microsoft.
