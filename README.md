# UnBoundScoreboard

A lightweight custom sidebar scoreboard made for the UnBound survival server.

## Features

- Paper 26.3 target, built with Java 25.
- UnBound aqua/gray scoreboard theme.
- Player name and playtime.
- Vault economy balance (Vault is optional; balance shows as N/A if no economy provider is available).
- Player kills and deaths.
- Ping and online player count.
- Configurable title, lines, colors, and update interval.
- /ubscoreboard toggles the scoreboard for yourself.
- /ubscoreboard on and /ubscoreboard off explicitly enable or disable it.
- /ubscoreboard reload reloads the configuration (admin permission).

## Build

GitHub Actions builds the plugin automatically when changes are pushed to main. Download the UnBoundScoreboard artifact from the successful workflow run, extract the ZIP, and put UnBoundScoreboard.jar in the server plugins folder.

## Install

1. Make sure Vault and your economy provider (such as EssentialsX Economy) are installed if you want the balance line.
2. Disable or remove ScoreboardPL before testing. Two sidebar plugins will compete to control the same scoreboard.
3. Upload UnBoundScoreboard.jar to plugins.
4. Restart the server.
5. Edit plugins/UnBoundScoreboard/config.yml to customize the layout.

## Commands

- /ubscoreboard — toggle your scoreboard.
- /ubscoreboard on — enable it.
- /ubscoreboard off — disable it.
- /ubscoreboard reload — reload config (permission: unboundscoreboard.admin).

Players have unboundscoreboard.use by default. Admin permission defaults to operators.

## Placeholders

Use these in scoreboard.lines:

- %player_name%
- %playtime% — formatted as minutes, hours/minutes, or days/hours.
- %vault_balance%
- %player_kills%
- %player_deaths%
- %player_ping%
- %server_online%
- %server_max_players%
- %server_name%
