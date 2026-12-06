# Course-Venue-Lecturer Timetable System
Java Swing app that generates a clash-free timetable and exports to Excel and PDF.
Run: javac TimetableSystem.java && java TimetableSystem
# Course - Venue - Lecturer Timetable System

A Java desktop (Swing) application that builds a university lecture timetable with no clashes and exports it to **Excel (.xlsx)** and **PDF**.

The layout follows the common university format: days (Monday to Friday) across the top, hourly time slots down the side, and the course, venue and lecturer in each cell. The university name, department and title are editable in the program.

## Features

- Enter lecturers, venues (with capacities) and courses through a graphical interface
- Automatic scheduling with these rules:
  - a lecturer cannot teach two classes at the same time
  - a venue cannot host two classes at the same time
  - a student group cannot have two classes at the same time
  - a venue must be large enough for the class
  - weekly hours are split into blocks of at most 2 hours and spread across the week
- View the timetable by **class**, **lecturer** or **venue**
- Export every view to **Excel** (one sheet per view) and **PDF** (one page per view)
- No external libraries: the Excel and PDF files are written by the program itself

## Requirements

- Java JDK 11 or newer (tested with JDK 17)

Check with:

```bash
javac -version
```

On Debian/Ubuntu (including Chromebook Linux):

```bash
sudo apt install default-jdk
```

## How to run

```bash
git clone https://github.com/iwekamario/course-venue-lecturer-timetable.git
cd course-venue-lecturer-timetable
javac TimetableSystem.java
java TimetableSystem
```

## How to use

1. **Lecturers tab**: type a name and click **Add lecturer**.
2. **Venues tab**: type a venue name and its capacity, then click **Add venue**.
3. **Courses tab**: enter the course code, title, lecturer, student group (for example `CSC 300L`), number of students and hours per week, then click **Add course**.
   - Click **Load sample data** to fill in an example and try the program quickly.
4. **Timetable tab**:
   - Edit the university, department and title boxes if needed.
   - Click **Generate timetable**.
   - Use **View by** to switch between Class, Lecturer and Venue.
   - Click **Export to Excel (.xlsx)** or **Export to PDF** and choose where to save.

If a class cannot be placed, a red message under the timetable names it. Add a larger venue, split the class group or reduce the hours, then generate again.

## Test without opening a window

```bash
java TimetableSystem --demo
```

This creates `demo_timetable.xlsx` and `demo_timetable.pdf` using the sample data.

## Simpler version

`SimpleTimetable.java` is a smaller program where you add each class yourself (course, lecturer, venue, day, time, hours). It warns you if a lecturer or venue is already busy, and exports the weekly grid to Excel and PDF.

```bash
javac SimpleTimetable.java
java SimpleTimetable
```

## Customising

The days and time slots are defined at the top of `TimetableSystem.java` (`DAYS` and `PERIODS`). Change them to match your own timetable template.

## How the scheduler works

Courses are sorted so the largest classes choose first. For each course the program tries the least busy days first, then each start time, and books the first slot where the lecturer, the student group and a big enough venue are all free. It uses the smallest suitable venue so large halls stay available for large classes. This is a simple greedy method, so on very tight data it can fail to place a class even when a perfect timetable exists.

## Author

Iweka Mario
