# Sample Symfony apps

Symfony 8.2 apps (PHP 8.6) for testing the Container Inspector plugin by hand, in the sandbox
PhpStorm started with the plugin's **Run IDE** run configuration. They are not part of the built plugin.

## Setup

Only the sources are in git. `vendor/`, `var/` and the thousands of generated classes are not, so build the apps first
(needs PHP and Composer):

```bash
./setup.sh                  # all apps
./setup.sh huge edge-cases  # only some
```

For each app this runs `bin/generate.php`, `composer install` and a dev cache warmup, which writes the compiled container.

## Using them

Open an app folder in the sandbox IDE (File → Open), then open the **Container Inspector** tool window.
Every project has a `.container-inspector.yaml` with ready-made configs (container path and groups),
so the configs show up in the plugin's config dropdown. If not, use this path:

```
var/cache/dev/App_KernelDevDebugContainer.xml
```

| App | What it covers | `<service>` elements in XML | App (`App\…`) services | XML size | Compile time |
|---|---|---:|---:|---:|---:|
| `small-baseline` | Sanity check: 3 modules (Catalog, Orders, Users), controllers → services → repositories, shared hubs, a tagged iterator | 364 | 46 | 160 KB | 0.2 s |
| `large-flat` | 25 modules × (20 controllers, 100 services, 76 repositories, subscriber, command); 2–5 dependencies each | 7,392 | 4,982 | 2.6 MB | 1.4 s |
| `huge` | Same shape with 100 modules; 100 groups in the config | 29,092 | 20,107 | 10 MB | 5.4 s |
| `deep-chains` | Chains 250 and 300 deep, a hub used by 2,000 services, an aggregator with 500 dependencies, a 30×30 lattice with a huge number of paths | 4,266 | 3,984 | 980 KB | 1.2 s |
| `edge-cases` | Stacked decorators, alias chains, factories, tagged iterators/locators, service subscriber, lazy, abstract parents, synthetic, circular refs, non-shared, env/params, unicode/emoji/slash ids, very long ids/classes, missing class, deprecated | 380 | 49 (+ odd `app.*` ids) | 152 KB | 0.2 s |
| `real-world-bundles` | `symfony new --webapp` (Doctrine, Security, Messenger, Mailer, Notifier, Twig, Forms, Profiler, Monolog, UX…) + API Platform, Workflow, Scheduler, Lock, Rate Limiter, UX Live Component + a small app layer | 2,294 | 20 | 1.5 MB | 1.2 s |

The `<service>` count includes aliases and inline (anonymous) service definitions, and the framework's own services.

## Regenerating

Each project keeps its generator in `bin/generate.php` (the layered ones take optional sizes):

```bash
cd large-flat
php bin/generate.php            # defaults: 25 modules, 20 controllers, 100 services, 76 repositories
php bin/generate.php 40 20 100 76   # bigger: [modules] [controllers] [services] [repositories]
php -d memory_limit=-1 bin/console cache:clear
```

`./setup.sh <app>` does the same with the default sizes.

- `small-baseline`, `large-flat`, `huge`: same generator, different defaults. Only `src/Module` and `src/Shared` are rewritten (and ignored by git).
- `deep-chains`: `php bin/generate.php [chainDepth=250] [hubConsumers=2000] [fanOutLeaves=500] [latticeSize=30]`. It rewrites `src/Chain`, `src/Hub`, `src/FanOut` and `src/Lattice` (ignored by git). All services are public (`config/services.yaml`) so Symfony neither removes nor inlines them.
- `edge-cases`: `bin/generate.php` writes the classes (tracked in git, so you can read them); the interesting wiring is in `config/services.yaml`.
- `real-world-bundles`: `bin/generate.php` writes entities (API resources), repositories, a message handler, voter, listener, cron task, Twig filter, command and controller.

The container XML is written whenever the dev container is rebuilt (`cache:clear` / `cache:warmup` in `APP_ENV=dev` with debug on).

## What to test

- **Load time and memory**: load `huge` (29k services, 10 MB). Compare the plugin's load time with `large-flat`, and watch the IDE's memory indicator. When a view has more than the layout limits (6,000 services or 15,000 dependencies by default, in Settings | Tools | Container Inspector for Symfony), or its estimated layout memory does not fit in half of the IDE's free heap, the plugin shows a grid and a banner above the graph. The banner shows the estimated memory and time and offers to raise the limits and lay out the view anyway. With the default 2 GB IDE heap, `huge` and the default config of `large-flat` start as a grid. If a layout you asked for runs low on memory, it is stopped, the view stays a grid, and the banner suggests Help | Change Memory Settings.
- **Layout**: groups (100 in `huge`), the "Single Nodes" toggle, the vendor toggle and focus mode. Also check minify via the second config in each project.
- **Search**: search for `Manager` in `huge` (thousands of hits), then step through the results with previous/next.
- **Expanding nodes**: expand `App\Hub\SharedHub` (2,000 dependents) and `App\FanOut\Aggregator` (500 dependencies) in `deep-chains`. Also expand `App\Shared\Logger` in `huge` (thousands of dependents) and `App\Shared\Handler\HandlerRegistry`, whose tagged iterator covers every fifth service.
- **Trace**:
  - Full trace from `App\Chain\Straight\Link000` (250 levels).
  - Trace on hover in the lattice: `App\Lattice\Node_00_00` has a combinatorial number of paths to `Node_29_29`.
  - The circular references `App\Circular\Alpha` ↔ `Beta` and `Gamma` ↔ `Delta` in `edge-cases`.
- **Link with editor / navigation**: open a generated class and check that its node is selected; double-click a node to open the class. In `edge-cases`, also try the ids without a class file (`app.ghost_service`), the unicode/emoji ids and the very long class name.
- **Coverage display**: none of these apps has PHPUnit coverage set up. Coverage needs a test run with Xdebug or PCOV in the sandbox IDE.

## Parser bugs these apps found (fixed)

1. **Anonymous inline services became one service with an empty id.** Symfony writes inline definitions as `<argument type="service"><service class="…">…</service></argument>`, with no `id`. The parser now reads only top-level `<service>` elements. An inline definition becomes an argument of its parent, and the services it references count as the parent's dependencies.
2. **One invalid tag attribute broke the whole file.** Symfony writes tag attribute names unescaped, for example `<tag … attribute with spaces="value"/>`, which makes the XML invalid. If the strict parse fails, the plugin now renames bad attribute names (`attribute_with_spaces`), loads the container, and shows a "Container loaded with warnings" balloon. `edge-cases` keeps this case enabled on purpose.

The compiled containers of `small-baseline` and `edge-cases` are copied into `src/test/resources/containers/` (with the absolute project path replaced by `/sample-apps`), and `SampleAppContainersTest` checks both bugs against them. After changing either app, rebuild it and copy the XML again.

Layout times (vendor services on, groups from the default config): small-baseline 0.5 s, real-world-bundles 0.3–0.7 s (was 18 s before graphs over 300 services got the faster layout settings), large-flat about 13 s, huge falls back to the grid.

Warm parse times: small-baseline 3 ms (291 services), large-flat 42 ms (7,297), huge 148 ms (28,922), deep-chains 12 ms (4,197), edge-cases 5 ms (292, 1 warning), real-world-bundles 18 ms (1,704).
