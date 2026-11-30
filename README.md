# LuTrex – home-screen app

This folder is the installable version of LuTrex (works offline, data stays on the phone).

## Put it on your iPhone
1. Host the folder on any HTTPS site. Easiest: go to app.netlify.com/drop on a computer and drag this `app` folder onto the page. (GitHub Pages works too.)
2. Open the address in **Safari** on the iPhone.
3. Share button → **Add to Home Screen**.

## Reminders
Settings (slider icon) → **Add to Calendar (.ics)**. iPhone Calendar imports every flight, ferry, ride, check-in/out and activity with an alert before it (the "Reminder" field on each item). Re-export after changes.
"Allow alerts" also shows notifications while LuTrex is open.

## Moving data
Settings → Save backup / Load backup moves your trip between the preview on claude.ai and this app.

## Import from Excel
Settings → **Get template** downloads `LuTrex-template.xlsx` (tabs: Accommodation, Travel, Activities). Fill it in (delete the grey EXAMPLE rows), then Settings → **Import Excel**. LuTrex lists any rows with problems and lets you **Add to my trip** or **Replace my trip**. Excel reading uses SheetJS (`xlsx.mini.min.js`, bundled so it works offline).

## Tickets
Every accommodation, travel and activity has a **Tickets** section: add PDFs, screenshots or photos, plus an optional ticket link. Files are kept on the phone (IndexedDB) and are included in Save backup. A green ticket badge on an item opens the ticket straight away. PDFs are shown with PDF.js (`pdf.min.js`, `pdf.worker.min.js`, Apache-2.0, see `pdfjs-LICENSE.txt`), bundled so tickets open offline.
