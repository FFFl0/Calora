# Calora

Calora is an Android food diary. It counts calories and protein/fat/carbs (БЖУ), tracks weight and analyses eating habits. Built with Kotlin, Jetpack Compose, Room, DataStore, Retrofit, CameraX and ML Kit, with optional sync through Supabase.

## Design system

**Direction:** editorial wellness on a Swiss grid. Content is separated by rules, typography and white space, not by stacks of cards.

| Token | Value | Role |
|---|---|---|
| `paper` | `#F6F4ED` | Page background (warm milk) |
| `ink` | `#252720` | Text, structure, primary actions |
| `olive` | `#78836A` | On track: progress, within target |
| `tomato` | `#D8795B` | Attention: over target, the "Add" action, accents |
| `sand` | `#E6E0D3` | Quiet surfaces: tracks, inputs, tags |
| `card` | `#FFFFFF` | Only for raised plates (sheets, photos) |

* **Type.** Manrope (headlines; light-weight tabular numerals for big figures), Inter (body text) and IBM Plex Mono (uppercase labels, units, indices). The scale is steep: an 88 sp figure sits next to an 11 sp label.
* **Shapes.** 4 dp corners on controls and 8 dp on plates. Nothing is pill-shaped.
* **Icons.** `ui/icons/CaloraIcons.kt` is the app's own set: a 24 grid, 1.6 stroke, flat caps, built only from straight lines and quarter arcs.
* **Components** (`ui/components`): `SectionHead` (ink rule + mono kicker with an index), `LineField` (underline input), `RuledTabs` (text tabs with a sliding underline), `CalorieScale` (a horizontal ruler instead of a ring), `MacroBar`, `GoalBars`, `TrendLine`, `AdherenceGrid`, `EnergySplit`, `CaloraSheet`, empty, loading and error states.
* **Colour in charts.** The brand palette's olive and tomato are hard to tell apart with protanopia (validator ΔE 3.8). So colour never carries meaning on its own:
  * macros are labelled bars and small multiples;
  * calorie charts use a single series;
  * overshoots are marked with a "+" or "СВЕРХ" text label.
* **Dark mode.** A "night edition" built from the same palette.

## Screens

| Screen | What it does |
|---|---|
| **Today** | Remaining calories as the hero figure, goal − eaten + activity as a formula, a ruler scale, three macro bars, meals with times, items and photo thumbnails, a weight line, an "Add food" button, day switching and "Same as yesterday". |
| **Diary** | Month calendar with a fill bar per day, the day's summary and energy split, editable meals and a day note with autosave. |
| **Add food** | Search of the local catalogue (instant, offline) plus Open Food Facts; barcode; photo; manual entry; recipes; Recent / Favourites / Mine; quick add with undo. |
| **Product / entry** | Portion grams with a stepper and presets; calories and macros recalculate live; meal choice; favourites; edit and delete an entry with undo. |
| **Scan** | CameraX viewfinder with Photo and Barcode modes, torch, gallery and meal choice. Barcodes are read by ML Kit and looked up locally, then in Open Food Facts, then offered for manual entry. |
| **Scan review** | Analysis stages, an editable table of ingredients (DATABASE / ESTIMATE source, confidence, grams), swapping in a database product, adding a component and a note that the result is an estimate. |
| **Insights** | Week / Month / 3 months; average calories, daily bars with a goal line (tap for the value), target adherence, macro small multiples, weight for the period, personal observations, PDF report and history. |
| **Weight** | Current weight, start → target track, 28-day trend (least squares), forecast, chart with ranges, achievements and measurement history. |
| **Profile** | Body data and goal, daily norms (automatic or manual), recipes, my products, units, theme, reminders, AI key, sync, CSV export and Premium. |

## Logic

* **Targets.** Mifflin–St Jeor × activity factor. The goal adjusts this by −20 % / 0 / +12 %, with a floor of 1200/1500 kcal. Protein is 1.5–1.8 g/kg, fat 28 % of energy and carbohydrates take the rest. Automatic norms are recalculated with every weigh-in. Manual norms stay fixed until you reset them.
* **Diary entries.** Each entry stores a copy of the product's per-100 g values, so editing the catalogue doesn't rewrite history.
* **Recipes.** Values per 100 g = sum of the ingredients ÷ the weight of the finished dish. Cooking loss is taken into account.
* **Photo analysis** (Premium only, with the user's own API key)
  * Providers: Claude (Anthropic SDK, `claude-opus-5-5` by default, server-side refusal fallback `fallbacks: "default"`), OpenAI and OpenRouter (Chat Completions with a strict JSON schema; OpenRouter retries without it for models that don't support it), Google Gemini (`generateContent`, JSON response). The model is editable per provider.
  * Close matches from the catalogue replace the model's per-100 g values.
  * The result goes through a review screen and is saved as `estimated = true`.
* **Data.**
  * Room is the source of truth and every row is tied to `userId`. Writes mark rows dirty.
  * Sync pushes dirty rows (upsert, last-write-wins by `updated_at`) and pulls changes since the last sync. Deletions are soft, so they reach other devices.
  * The diary works without internet.
* **Accounts.** A local account (PBKDF2-SHA256, 120k iterations) is always created. If Supabase is configured, the account is also registered in Supabase Auth with the same `user_id`.
* **Monetisation.** Google Play Billing subscriptions `calora_premium_monthly` and `calora_premium_yearly`. Calorie counting, the diary, the database, macros, basic analytics and weight are never locked.

## Building

```bash
./gradlew :app:assembleDebug        # APK: app/build/outputs/apk/debug
./gradlew :app:testDebugUnitTest    # calculation tests + Robolectric screenshots in app/build/screens
```

Requirements: JDK 17+, Android SDK platform 36 (compileSdk; target stays 35) and Android Studio Meerkat or newer (AGP 8.9).

### Cloud sync (optional)

1. Create a Supabase project and run `supabase/schema.sql` (tables + RLS).
2. Create `secrets.properties` in the project root. It is not committed to git.
   ```
   SUPABASE_URL=https://<project>.supabase.co
   SUPABASE_ANON_KEY=<anon key>
   ```

Without these keys the app runs in local-only mode, and Profile shows sync as unavailable.

### Community recipes (moderated)

Users with a cloud account can publish their own recipes. A recipe becomes visible to everyone only after a moderator approves it.

* The tables, RLS policies and the `recipe-photos` storage bucket are in `supabase/schema.sql`. Run it again to add them to an existing project.
* To make someone a moderator, run in the SQL editor:
  ```sql
  insert into public.moderators (user_id) select id from auth.users where email = 'you@example.com';
  ```
  Moderators see a «Модерация рецептов» button on the Recipes screen. They approve a recipe or reject it with a reason, which the author sees.
* Authors can only ever write `pending`: every edit sends the recipe back to moderation, and a trigger clears the previous review. Approved recipes are readable with the anon key, cached on the device and searchable offline.

### Premium photo analysis

Each user picks a service (Claude, ChatGPT, Gemini or OpenRouter) and enters their own API key in Profile → «Анализ фото». The key is stored only on the device. For a public release it's better to proxy requests through your own backend (for example a Supabase Edge Function) and not ship a key in the client.

### Health Connect

Profile → Health Connect. The app reads steps, active calories and weight; it never writes. Active calories replace the day's manual activity. Weight from smart scales is imported only for days with no measurement in Calora. The privacy rationale screen Health Connect requires is `HealthRationaleActivity`. Google Play asks for a health-data declaration in Play Console before an app with these permissions can be published.

### Billing

Premium is sold through two stores with the same subscription IDs, `calora_premium_monthly` and `calora_premium_yearly`. When both are available the Premium screen lets the user choose.

* **Google Play.** Create the subscriptions in Play Console.
* **RuStore** (Russian cards, SBP, SberPay; Pay SDK 11.2.0). Publish the app in RuStore Console, enable monetisation, create the subscriptions there, and add the app ID (the number in `console.rustore.ru/apps/<ID>`) to `secrets.properties`:
  ```
  RUSTORE_CONSOLE_APP_ID=<ID>
  ```
  Without it RuStore payments stay off. RuStore requires the build to be signed with the same key as the APK uploaded to RuStore Console, so test payments with a release-signed build. Bank apps return to the app through the `calorapay://` scheme.
* VK's tracer library, which the Pay SDK depends on, is kept in `third_party/m2`, because Maven Central serves its `.aar` files only intermittently.

Debug builds include a «Тестовый Premium» switch in Profile (7 days) for testing without a store.

## Architecture

```
data/db        Room: entities, DAOs, database
data/prefs     DataStore: session and per-user settings
data/remote    Retrofit: Open Food Facts, Supabase
data/ai        MealAnalyzer: Claude, OpenAI, Gemini, OpenRouter
data/repo      Repositories: auth, foods, diary, weight, profile, recipes, sync
domain         Calculations: targets, formatting, achievements
billing        Google Play Billing
work           WorkManager: reminders, background sync
export         CSV and PDF reports
ui/theme, ui/components, ui/icons   Design system
ui/<screen>    Screens + ViewModels (MVVM, StateFlow)
```

Dependencies are wired by hand in `AppContainer`. ViewModels get the container through `appViewModel { }`.

Food data: the Calora reference catalogue (`assets/foods_seed.csv`, ~190 items, per 100 g) and [Open Food Facts](https://openfoodfacts.org) (ODbL).
