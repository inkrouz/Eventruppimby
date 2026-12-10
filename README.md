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

## Анимации босса (RuppimBoss v3)
Ресурспак: `resourcepack/RuppimBoss/` (исходники) и `RuppimBoss.mcpack` (собранный, версия 1.3.0).
Пересборка: `python3 tools/make_pack_v3.py` (скрипт идемпотентный). `make_pack.py` в корне - старый генератор v1, его запускать не нужно: он перезапишет пак.

Что есть в паке: idle, idle_fidget (редкие «живые» движения), look (голова следит за целью), walk, rage_loop + rage_walk (тяжёлая походка в ярости),
attack / attack_b (прямой и обратный удар, чередуются), slam, roar, spin, flip (сальто вокруг центра корпуса), leap, combo, turn_l / turn_r,
hurt_l / hurt_r / hurt_b / hurt_heavy (реакция на удары по боссу), stagger (оглушение), spawn (появление), taunt (насмешка), death (2.8 с).

Настройки новых реакций - в `decay.yml`, разделы `skills.hurt`, `skills.stagger`, `skills.spawn`, `skills.taunt`, `skills.death`, `skills.look`, `skills.attack.alternate`.
Если босс при ударе отклоняется не в ту сторону - `skills.hurt.mirror: true`.
