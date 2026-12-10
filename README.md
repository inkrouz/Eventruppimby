# Eventruppimby

Плагин ивентов для Ruppim (Lumi). Сборка: `./build.sh` или GitHub Actions.

## Установка
1. `EventsPlugin.jar` в `plugins/` (старый jar удалить).
2. `RuppimBoss.mcpack` в `resource_packs/`, включить `features.enable-experiment-mode`.
3. `RuppimHud.mcpack` в `resource_packs/` (табло в углу экрана, см. раздел «Табло в углу»). Без него игроки увидят текст табло над хотбаром.
4. LumiEconomy в `plugins/` для выплат.

## Распад
1. Рамка портала, как портал в ад: `/event pos1`, `/event pos2` — плоская стена, затем `/event decay frame`. Блок в руке не нужен: обсидиан и портал строятся сами.
   Пока ивента нет, игроку в портале пишется «Ивента Распад сейчас нет».
2. Мир телепорта во время ивента: `/event decay world <мир>` (или в меню «Настройки»). Если в мире есть точка `top` — игрок попадёт на неё, иначе на спавн мира.
3. Вторая рамка (после ивента): выделить область на карте и `/event decay frame2`. Мир: `/event decay world2 <мир>`.
   Во время ивента она закрыта, после ивента телепортирует в указанный мир (пусто = точка `exit`). Убрать: `unframe2`. Сбросить мир: `/event decay world -`.
4. В мире арены: `/event decay set boss`, `set mob` (несколько), `set split` (стоя на высоте границы PvP). `set top` / `set exit` нужны, только если мир не указан.
5. `/event decay` — меню: настройки, лут, запуск.

## Табло в углу (HUD)
Над хотбаром больше ничего не показывается: таймеры экшнбаром и боссбар Распада убраны везде.
Вместо этого, пока ивент идёт, в правом верхнем углу появляется маленькое табло: первая строка - название ивента, вторая - координаты. Таймера на табло нет.
Работает для всех ивентов: обычные (отсчёт / открыт), вечные, постройки с ключом (рейд) и режим блоков, плюс Распад.
В ядре Ruppim табло уже встроено во встроенный пак ядра (`ruppim_icons.mcpack`, v1.0.11+), отдельный пак не нужен. `RuppimHud.mcpack` нужен только на ядре без этого пака, и не включайте оба сразу (они правят один и тот же экран). Исходники `resourcepack/RuppimHud/`, пересборка: `python3 tools/make_hud_pack.py`).
Позиция (прижата к правому верхнему краю, отступ 0) и размер текста - переменные `$evhud_x`, `$evhud_y`, `$evhud_scale` в `resourcepack/RuppimHud/ui/hud_screen.json`.

Настройки обычных ивентов - блок `hud:` в `config.yml` (добавляется сам при первом запуске, применить: `/event reload`):
- `hud.enabled` - общий выключатель, `hud.audience` - `all` или `world`. Табло показывает один блок (ближайший ивент): плашка с названием и отдельная плашка с координатами.
- `hud.states.<состояние>.show / line1 / line2` - что писать для `countdown`, `open`, `raid`, `raid-closing`, `blocks`.
  Подстановки: `{title} {name} {place} {world} {x} {y} {z} {time} {opened} {total} {left}`.
- `hud.events.<имя ивента>` - свои тексты или `enabled: false` для конкретного ивента.

Распад: `decay.yml` -> `show-hud` (есть в меню настроек), тексты `messages.hud-title`, `hud-countdown`, `hud-running`.

## Голограммы
`/event` → ивент → «Голограммы».

## Анимации босса (RuppimBoss v3)
Ресурспак: `resourcepack/RuppimBoss/` (исходники) и `RuppimBoss.mcpack` (собранный, версия 1.5.0).
Пересборка: `python3 tools/make_pack_v3.py` (скрипт идемпотентный). `make_pack.py` в корне - старый генератор v1, его запускать не нужно: он перезапишет пак.

Что есть в паке: idle, idle_fidget (редкие «живые» движения), look (голова следит за целью), walk, rage_loop + rage_walk (тяжёлая походка в ярости),
attack / attack_b (прямой и обратный удар, чередуются), slam, roar, spin, flip (сальто вокруг центра корпуса), leap, combo, turn_l / turn_r,
hurt_l / hurt_r / hurt_b / hurt_heavy (реакция на удары по боссу), stagger (оглушение), spawn (появление), taunt (насмешка), death (2.8 с).

Настройки новых реакций - в `decay.yml`, разделы `skills.hurt`, `skills.stagger`, `skills.spawn`, `skills.taunt`, `skills.death`, `skills.look`, `skills.attack.alternate`.
Если босс при ударе отклоняется не в ту сторону - `skills.hurt.mirror: true`.
