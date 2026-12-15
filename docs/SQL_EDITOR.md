# SQL Editor Guide

DataForge Studio provides a multi-tab RichTextFX SQL editor designed for everyday development and administration.

## Features

- **Syntax Highlighting**: SQL keywords, built-in functions, string literals, numeric constants, `--` / `/* */` comments, and operators.
- **Line Numbers & Active Line Highlight**: Clear line gutter and subtle caret-line highlighting.
- **Bracket Matching**: Moving the caret beside `(`, `)`, `[`, or `]` highlights the matching delimiter.
- **Auto-Indentation**: Preserves line indentation and indents after an opening `(`.
- **Metadata Autocomplete**: Press `Ctrl + Space` (or type `table_name.` or 2+ characters when auto-popup is enabled) to complete SQL keywords, functions, tables, and columns from the active connection.
- **SQL Formatting**: Press `Ctrl + Shift + F` or click **Format** to reformat SQL according to your configured style (`Keywords Uppercase`, `Keywords Lowercase`, or `Compact`) and tab size.
- **Find & Replace**: Press `Ctrl + F` for Find or `Ctrl + H` for Find & Replace inside the active editor tab.
- **Destructive SQL Protection**: Executing `DROP`, `TRUNCATE`, `DELETE` without `WHERE`, or `UPDATE` without `WHERE` triggers a confirmation prompt before running.
- **Transaction Controls**: Toggle **Auto-Commit**, or use **Begin**, **Commit**, and **Rollback** on the toolbar. The status bar displays pending uncommitted changes.
- **Query Analysis (`EXPLAIN`)**: Click **Explain** to inspect the database-provided query plan alongside measured execution duration and masked SQL in the **Query Analysis** right panel.

## Keyboard Shortcuts

| Shortcut | Action |
| --- | --- |
| `Ctrl + N` | New SQL tab |
| `Ctrl + O` | Open `.sql` file |
| `Ctrl + S` | Save `.sql` file |
| `Ctrl + Enter` / `F5` | Execute current statement or selection |
| `Ctrl + Shift + Enter` | Execute full SQL script |
| `Ctrl + F` | Find in editor |
| `Ctrl + H` | Replace in editor |
| `Ctrl + Space` | Trigger autocomplete |
| `Ctrl + Shift + F` | Format SQL |
| `Ctrl + /` | Toggle `--` line comment |
| `Ctrl + Tab` | Next workspace tab |
| `Ctrl + W` | Close current tab |
| `Escape` | Close autocomplete popup or find/replace bar |
