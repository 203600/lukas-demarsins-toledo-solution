# Safety

## Report a problem

Found a way in which the app could leak a login, grades or files, or run something it shouldn't? Report it privately with [Report a vulnerability](../../security/advisories/new), and not in a public issue. Say which version you have and how to see the problem. Leave out your password, cookies, student number, grades and calendar link.

Only the newest version gets fixes.

If you think someone else has your KU Leuven password or login, change your password at KU Leuven and contact the KU Leuven ICT Service Desk. The makers of this app can't do that for you.

## Get the real app

Only download the app from the releases of this repository. A copy from somewhere else can be changed to steal logins. Each release has a SHA-256 number to compare with, and GitHub builds the installer from the code that you can read here.

## What the app promises

- It never reads or stores the KU Leuven password.
- It sends a login cookie only to the KU Leuven sites that the cookie is for, and only over an encrypted connection.
- It has no server, account, advertising or tracking.
- It never starts programs, scripts or Office files with macros from a course.
- On a shared computer, it erases what it stored when it closes.

`src/test` has tests for the cookies, the files and the shared computer. The README says [what stays on your computer](README.md#is-it-safe).
