# Risiti (Android)

WhatsApp-style bookkeeping assistant for small shops, built with Kotlin, Jetpack Compose, Material 3, Firebase Firestore, Google Sign-In, and Firebase AI Logic (Gemini).

## Core Features
- **Chat, Voice & Receipt Photo Logging**: Send natural-language text (English, Swahili, or Sheng), record voice notes, or attach receipt / M-Pesa screenshots. Gemini parses transactions into structured entries and replies with a clean receipt card.
- **Running Ledger & Credit Tracking ("Who Owes Me")**: Real-time Firestore-backed ledger for sales, expenses, and credit repayments, with 1-tap reversal (`Undo`), manual entry/editing, WhatsApp receipt sharing, and debt settlement reminders.
- **Month-End Summaries & CSV Export**: Interactive monthly cashflow bar chart, payment method breakdown (M-Pesa, Cash, Credit, Bank), streaming AI month-end reports shareable to WhatsApp, and CSV ledger export.
