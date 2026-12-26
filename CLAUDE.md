# Standing instructions

- The app lives here (`Psc-thulasi`). Its quiz questions live in the repo `pravithp/Psc-question` (`questions.json`). The app downloads that file at run time, and the build copies it into the APK as a fallback.
- Every time an app update is pushed, also add some new, accurate PSC-style questions to `Psc-question/questions.json` (same format, next free `id`, 4 options, `answer` = index of the correct option, vary the answer positions). Only add facts that are certain.
