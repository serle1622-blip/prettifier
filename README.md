# Itinerary Prettifier

A Java command-line tool that converts raw administrator flight itineraries into clean, customer‑friendly formatted text.

This project was built as a solution to the *Anywhere Holidays* itinerary‑prettifying challenge.  
It reads a text-based itinerary, processes airport codes, dates, times, whitespace, and outputs a polished version.

---

## Features

- Converts **IATA (#LAX)** and **ICAO (##EGLL)** codes into airport names  
- Converts **\*#CODE** into city names  
- Formats ISO8601 date/time expressions:
  - `D(…)` → `DD MMM YYYY`
  - `T12(…)` → `hh:mma (±HH:MM)`
  - `T24(…)` → `HH:mm (±HH:MM)`
- Handles Zulu time (`Z` → `(+00:00)`)
- Normalizes vertical whitespace (`\r`, `\f`, `\v`)
- Collapses multiple blank lines into a single blank line
- Supports **dynamic CSV column order**
- Detects malformed CSV (missing columns or empty cells)
- Does not overwrite output file on error

---

## Project Structure

This project consists of a single Java source file and supporting input files
used at runtime (input text and airport lookup CSV).
