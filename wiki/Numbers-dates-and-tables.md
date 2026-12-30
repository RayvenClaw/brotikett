Write these into a text or a code, and they are filled in when printing. The buttons under the text field insert the usual ones.

| You write | You get |
|---|---|
| `{date}` | Today, the way your phone writes dates |
| `{time}` | The time of day |
| `{date+14}` | The date in fourteen days (`{date-1}` is yesterday) |
| `{date:dd.MM.yy}` | Today in a pattern of your own |
| `{n}` | A number that counts up |
| `{name}` | The column `name` of a table, and so for every other name |

## Counting

With `{n}` the print sheet asks how many numbers, where to **start**, what to **count by** and how many **digits** (3 digits: 001, 002). The next print run goes on where the last one ended.

## Tables

One label is printed for each line of a CSV file. The first line names the columns:

```
name;room
Cables;Office
Screws;Cellar
```

A label with `{name}` and `{room}` then prints two labels. Commas, semicolons and tabs work as separators, and quotes may enclose anything. The file may be up to 1 MB. A spreadsheet can save such a file.

At most 500 labels can be printed in one go.
