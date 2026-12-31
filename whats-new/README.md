# What's new

One file per change that a user of the app can notice. The app shows them after an update ("What's new" in the pop-up
of the check), and every release on GitHub lists them. Changes nobody can notice (tests, build, clean-up) get no file.

Add the file in the same commit as the change. Its name is `<date>-<time>-<what>.json` (UTC), which also puts the newest first:

`2026-12-27-1130-log-again-meal.json`

```json
{
  "kind": "new",
  "en": "Log again on the Food tab asks which meal to log to.",
  "es-419": "...",
  "de": "..."
}
```

- `kind`: `new` for something added or improved, `fixed` for something that did not work before.
- One or two short sentences in every language, in the user's words: what they can do now or what works again, and where. No names from the code.
- The app remembers which files it has shown, so someone who skips releases sees everything they missed, once. Never
  rename a file: it would be shown again. Correcting its text is fine.
- `release` (the number after `0.1.`) is only for changes that were out before the app kept track of these files.

`WhatsNewTest` in `app` checks the files. `tools/release_notes.py` writes the text of the GitHub release.
