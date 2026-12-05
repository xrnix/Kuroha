## Kuroha contribution guidelines

+ If you want to **fix bugs** or **implement new features** that **already have an [issue](https://github.com/xrnix/Kuroha/issues):** please comment on the issue or assign it to yourself.
+ If you want to **implement a new feature:** open an issue or discussion first to ensure it fits the project.
+ In case you want to **add or fix a built-in manga source,** refer to the [parsers repository](https://github.com/Kotatsu-Redo/kotatsu-parsers-redo).

**Refactoring** and **UI/UX improvements** are welcome. Please keep the following principles in mind:

+ **Performance matters.** Keep database queries batched, avoid main-thread blocking, and prefer lightweight state updates.
+ Please **do not modify README or unrelated docs** unless fixing typos or outdated details.
+ **Avoid adding new dependencies** unless necessary—APK size and build speed matter.
