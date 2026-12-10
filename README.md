# Eventruppimby

Плагин ивентов для Ruppim (Lumi). Сборка: `./build.sh` или GitHub Actions.

## Установка
1. `EventsPlugin.jar` в `plugins/` (старый jar удалить).
2. `RuppimBoss.mcpack` в `resource_packs/`, включить `features.enable-experiment-mode`.
3. LumiEconomy в `plugins/` для выплат.

## Распад
1. `/event pos1`, `/event pos2` — плоская стена, блок в руку, `/event decay frame`.
2. В мире арены: `/event decay set top`, `set boss`, `set mob` (несколько), `set split` (стоя на высоте границы PvP).
3. В мире выхода: `/event decay set exit`.
4. `/event decay` — меню: настройки, лут, запуск.

## Голограммы
`/event` → ивент → «Голограммы».
