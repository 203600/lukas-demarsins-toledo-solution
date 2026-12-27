# Lukas Demarsin's Toledo solution

[Nederlands](README.nl.md)

Toledo, your timetable and your exams in one Windows app, for students of KU Leuven. In English, Dutch and French.

**This is not an official app of KU Leuven.** KU Leuven didn't make it, doesn't check it and can't help you with it.

![A course next to the list of courses](docs/course.png)

![A week in the agenda](docs/week.png)

The courses in these pictures are made up.

## What it does

- **Toledo**: your courses, files, announcements, grades and deadlines, and what's new
- **Without internet**: saves the files of your courses on your computer. Videos too, if you turn that on.
- **When Toledo is down**: opens KU Leuven's temporary archive, if there is one
- **Agenda**: a week with your classes, deadlines and what you add yourself
- **Exams**: your schedule from KU Loket, with a countdown
- **Libraries**: how busy they are, and booking a seat
- **Print, Mail and KU Loket** with the same login
- **Reminders** as Windows notifications, if you turn them on

## Install

You need Windows 10 or 11, 64-bit.

1. Download **Toledo-solution.msi** from the [latest release](../../releases/latest).
2. Open it. Windows may say **"Windows protected your PC"**. That is because the installer has no paid certificate that tells Windows who made it. It would say this about any such program, so only go on if you got the file from this page: click **More info**, then **Run anyway**.
3. Open the app from the Start menu and say whether you share the computer.
4. Click **Log in with KU Leuven**. The login page is KU Leuven's own. Check that it says `https://idp.kuleuven.be` at the top before you type your password.

You don't need to be an administrator. To update, install the newer file over the old one. To remove the app, first click **Settings > Erase all my data**, then remove it in Windows under Settings > Apps.

To check that your download is the same file as on this page, run `Get-FileHash Toledo-solution.msi` in PowerShell and compare it with `Toledo-solution.msi.sha256`.

## Is it safe?

**Your password.** You type it on KU Leuven's own page, in Microsoft's browser part of Windows. The app doesn't read or store it.

**Your login.** After you log in, KU Leuven gives the app a cookie, like it does to a browser. The app only sends it back to KU Leuven's own addresses, over an encrypted connection. On your own computer it is stored encrypted with your Windows account.

**Your courses and grades.** They go from KU Leuven straight to your computer. There is no server of this app, no account, no advertising and no tracking. The makers can't see anything.

**What stays on your computer.** Everything is in `%LOCALAPPDATA%\ToledoSolution`. Saved files, grades and announcements are not encrypted there, so anyone who can use your Windows account can open them. Lock your screen, and don't let others use your account.

**When something goes wrong.** The app notes the kind of error and the place in its code in `errors.txt` in that folder, without your data. It sends it to nobody. You can add it when you report a problem.

**A shared computer.** Choose **Others use it too**. When you close the app, it erases your login and everything it saved. If the computer stops while the app is open, it erases that the next time the app starts. Files that you saved somewhere else yourself, such as in Downloads, stay.

**Files from Toledo.** They get the same mark as files from the internet, so Word opens them protected. The app never starts programs or scripts that are in a course. It only shows you where they are.

**Which sites the app contacts.** KU Leuven, the calendar link in your KU Loket for your timetable, and GitHub to see if there is a newer version. Mail opens Microsoft's Outlook. A page from KU Leuven can load things from other sites, just like in a browser. The browser part is Microsoft's, and like Edge it checks with Microsoft whether an address is known to be dangerous.

**Being kind to Toledo.** The app saves one file at a time with a pause in between, checks each course at most once a day, and stops when Toledo is too busy. It never downloads from KU Leuven's temporary archive by itself.

**What nobody can promise.** KU Leuven can change its sites, and then something can stop working or show the wrong thing. For what really matters, such as the hour of an exam or a deadline, check Toledo or KU Loket itself.

Found a safety problem? See [SECURITY.md](SECURITY.md).

## Change it yourself

With Java 21: `./gradlew run` starts the app on Windows, `./gradlew test` tests it, and `./gradlew packageMsi` makes the installer. The tests use a pretend KU Leuven on your own computer, so they never touch the real sites. The name and version of the app are in `gradle.properties`. For a release, raise `appVersion` there and push a tag with the same version, such as `v0.1.0`. GitHub then builds, tests and publishes the installer.

- `data/` reads Toledo, KU Loket and the libraries, and stores things on the computer
- `web/` shows KU Leuven's pages with WebView2, and holds the login
- `ui/` has the screens
- `Main.kt` starts it all

Never put real course files, names, student numbers, cookies or calendar links in the code, the tests, a picture or an issue. The build checks every library against `gradle/verification-metadata.xml`. After you change one, run `./gradlew --write-verification-metadata sha256 test createDistributable` and look at what changed.
