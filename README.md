# MythicMaces (Paper 1.21.11, Java 21)

24 limited-edition maces, each with one primary ability. Almost everything is configurable.

## Getting the .jar
Option A - no installs (GitHub):
  1. Make a free GitHub repo and upload this project's files (keep the .github folder).
  2. Open the Actions tab -> "Build jar" -> open the latest run -> download "MythicMaces-jar".
Option B - on your PC: install JDK 21 + Maven, then run build.bat (Windows) or ./build.sh (Mac/Linux).
Either way the plugin is target/MythicMaces-1.0.0.jar. Put it in your server's plugins folder.

## How it works
- Every mace can only be crafted a set number of times per server (craft-limit). Recipes start LOCKED:
  /mace unlock all   (admins)
- Default recipe: Mace in the centre, 4 Nether Stars in the corners, 4 catalyst items on the edges.
  Change any recipe in config.yml. Every mace needs a unique recipe.
- Controls are per player: /mace controls right_click | sneak_right_click | swap_hand
- /mace trust <player> stops your abilities hurting them and lets support abilities reach them.

## Customising
- config.yml: global `settings`, `messages`, and per-mace enabled / recipe / item / cooldown / damage / settings.
- /mace reload after editing the file.
- In game: /mace settings <mace>   shows every number.
         /mace set <mace> <setting> <value>   changes it and saves (cooldown, damage, craft-limit, enabled,
         display-name, tagline, or any ability setting like radius or duration-seconds).

## Maces (24)
Eminence, Imperium, Sovereignty, Oblivion, Extinction, Annihilation, Zenith, Eternity, Genesis, Judgment,
Cataclysm, Tempest, Requiem, Dominion, Absolution, Tectonic,
Pestilence, Maelstrom, Glacier, Phantom, Retribution, Pandemonium, Valor, Inferno

## Commands
/mace list | info | status | recipe <mace> | settings <mace> | controls <type> | trust <p> | untrust <p>
Admin (mythicmaces.admin, default op): give <player> <mace> | unlock|lock <mace|all> | resetcount <mace|all>
                                       | set <mace> <setting> <value> | reload
