# Cinema Seat Reservation

Requires JDK 17 or newer. Double-click `run.vbs` to start the app without a command window. To see the console output for troubleshooting, double-click `run.cmd`. You can also run the launcher from a terminal:

```text
.\run.cmd
```

The launcher uses the project folder automatically. PowerShell users can also run `.\run.ps1` or the Maven command directly:

```powershell
.\mvnw.cmd clean compile exec:java
```

The renderer uses OpenGL when a hardware driver is available and falls back to CPU rendering otherwise. To force CPU rendering:

```powershell
.\mvnw.cmd clean compile exec:java -Dcinema.renderer=cpu
```

The first run downloads Maven, the graphics dependencies, and the MySQL driver automatically.

## Source folders

Java files are in `src/main/java/`, grouped into `admin/`, `booking/`, `database/`, `graphics/`, `movie/`, `shared/`, `ticket/`, and `ui/`. The app starts from `src/main/java/CinemaReservation.java`. Images and other app resources stay in `src/main/resources/`.

## MySQL with XAMPP

Start the **MySQL** service in XAMPP before launching the app. Apache is only needed for phpMyAdmin. On startup, the app checks `127.0.0.1:3306` and creates the `cinema_reservation` database if it does not exist. MySQL connection settings can be overridden with environment variables:

```powershell
$env:CINEMA_DB_HOST = "127.0.0.1"
$env:CINEMA_DB_PORT = "3306"
$env:CINEMA_DB_USER = "root"
$env:CINEMA_DB_PASSWORD = ""
.\mvnw.cmd clean compile exec:java
```

After a successful cancellation in **MANAGE BOOKINGS**, admins can choose whether to print a cash refund receipt.

The defaults match a typical local XAMPP setup. On startup, the app creates the `cinema_reservation` database and its `movie_showings`, `admin_users`, `seat_prices`, and booking tables if needed. Customers choose a scheduled movie before entering the seat map; the initial movie list is empty until an administrator adds showings. The settings icon opens admin setup on first use and login afterward. Admin passwords are stored as salted PBKDF2-HMAC-SHA256 hashes. Admin tools can add, edit, and remove schedules, upload posters to `src/main/resources/posters`, and set prices for individual seats using the same interactive 2D/3D seat map as the kiosk. In 2D, click or click-and-drag across rows to highlight seats, apply one price to the selection, and save it. The **MANAGE BOOKINGS** tab requires selecting a movie showing before it displays occupied seats and bookings. Admins can reassign seats, change ticket type, or cancel bookings; seat-price differences must be settled manually in cash before saving. Canceled bookings remain in MySQL with their original ticket and payment history; canceled seats are released for new bookings. Bookings are stored per movie showing and seat, without customer names. Checkout currently simulates cash: it collects the amount received and calculates change. Initial payments, change, and later collections or refunds are saved and shown on tickets. Ended showings stay in the database for future history/statistics and are hidden from guest movie selection. After booking, a demo ticket prints automatically to the default printer. Closing the ticket shows a thank-you message, then returns to movie selection for the next customer. No real payment is processed, and demo tickets are not valid for entry. The app checks the connection every five seconds and shows a notice when the database disconnects or reconnects. If MySQL is unavailable at startup, an in-app loading screen lets you retry or continue offline; browsing can continue offline, but booking and admin booking changes require MySQL.

Statistics groups schedules by movie post. Double-click a row, choose a date to view its times and individual totals, and click column headers to sort; double-click a time or choose **VIEW SEAT HISTORY** to inspect its seat history. Showings with canceled bookings are archived rather than deleted when their schedule changes, preserving the original dates and payment history. New showing dates cannot be earlier than today. The ticket window remains closable while printing is pending.

Movie schedules use a month-navigation calendar and a clickable analog clock for choosing the date and 12-hour start/end times. The editor shows the duration and marks showings that end the next day. In **Edit Movie**, select a date to view or change only that date's time slots; use **CLEAR DATE SELECTION** to apply time additions or removals to every date. Overlapping showings in the same room remain blocked. Poster images preview in the editor as soon as they are selected; hover over and click the poster preview to open a zoomable view. Use the **DARK MODE / LIGHT MODE** switch in admin screens to change the appearance.

The guest movie chooser has a horizontal carousel and a scrollable list layout, switched with **Change Layout**. In the carousel, only the centered movie card shows **SELECT MOVIE**; clicking a side card, dragging, or using the mouse wheel browses movies. Side cards show the same poster, title, schedule, and description without a selection button. The list layout shows movies in compact, wide rows, with a **SELECT MOVIE** button on every row, and supports wheel and drag scrolling. Click a list poster to open a zoom view; use the slider or mouse wheel to zoom, drag to move the poster, and click outside the zoom controls to close it. The seat screen keeps the selected movie and its schedule visible while choosing seats. Long titles wrap and are shortened with an ellipsis when needed; hover over a title to see it in full. The focused carousel card grows and glows.

The 3D rendering source files are grouped in `src/main/java/graphics/`.

Seat selection starts in a 2D map. Select any number of available seats, including seats across rows or the aisle; the most recently selected seat is active by default and has a yellow **SELECTED** tag with a pointer. Hovering another seat does not change the active seat. The selected-seat panel appears below the seat guide and scrolls as needed; its dark seat list shows four consistently sized buttons per row. Click a seat button to choose which seat to preview, with a smooth camera transition when switching seats in 3D. **Preview Selected Seat** opens the seat view, and **Go Back** stays pinned and centered at the bottom of the seat-list placeholder while previewing from 2D. **3D Preview** opens the overview even when seats are selected, and **2D Seat Map** returns to the map. From the 3D overview, **Preview Selected Seat** or double-clicking a seat enters the seat view, where **Leave Seat** returns to the overview. The **Hide Seat Numbers** switch hides labels except for hovered or selected seats. The **Lights** switch controls the overhead circular spots and auditorium illumination in 3D, including the back rows; the fixtures remain visible when switched off. Lights start on. One checkout reserves the group with a single payment and ticket type, and the booking list shows the number and labels of tickets. The 3D scene is rendered at startup before the 2D map is shown.
