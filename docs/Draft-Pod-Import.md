# Import a Draft Pod

In Forge Desktop, open **Booster Draft**, choose **Import Draft Pod**, and select
the ZIP file. Forge adds the pod to your saved drafts, selects it, and sets up a
gauntlet against all the imported opponents. Press **Start** when you are ready.

To create a pod ZIP from another application, put the completed decks in this
layout:

```text
draft-pod/
  human.dck
  ai-1.dck
  ai-2.dck
  ...
```

Use ordinary UTF-8 Forge deck files with a name in `[metadata]` and cards in
`[Main]`. Include the other deck sections, such as `[Sideboard]`, where applicable.
Provide one to seven AI decks and number them consecutively from 1 in play order.
Forge ignores files outside `draft-pod/`. The ZIP can be up to 16 MB and each
deck file up to 256 KB.
