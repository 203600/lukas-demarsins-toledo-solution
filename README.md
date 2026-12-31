# Lukas Demarsin's Toledo solution

[Nederlands](README.nl.md)

Your Toledo courses and your exams in one Windows app, for students of KU Leuven. In English, Dutch and French.

**This is not an official app of KU Leuven.** KU Leuven didn't make it, doesn't check it and can't help you with it.

## Install

### [⬇ Download the app for Windows](https://github.com/203600/lukas-demarsins-toledo-solution/releases/latest/download/Toledo-solution.msi)

You need Windows 10 or 11. You don't need to be an administrator, and you don't need the green **Code** button on this page: that only gives you the source code.

1. **Download.** Click the link above. Your browser saves **Toledo-solution.msi** (about 110 MB) in your **Downloads** folder.
   - *Does the browser hold it back?* It does that with new programs that few people have downloaded. Open the list of downloads with **Ctrl+J** to see why. If it says the file is uncommon or not verified, you can choose to keep it there. If it says **virus** or **malware**, delete the file and [tell us](../../issues).
2. **Open the file.** Double-click **Toledo-solution.msi** in Downloads.
   - *Does Windows say "Windows protected your PC"?* Click **More info**, then **Run anyway**. Windows shows this because the app has no paid certificate that says who made it. Only do this with the file from this page.
3. **Click through the installer.** Leave the folder as it is and click **Next** until you see **Install**. Click that, and then **Finish**.
4. **Start the app.** Double-click **Lukas Demarsin's Toledo solution** on your desktop. It's in the Start menu too.
5. **Say who uses the computer.** Choose **Only I use it** or **Others use it too**. On a shared computer, everything is erased when you close the app.
6. **Log in.** Click **Log in with KU Leuven**. Check that it says `https://idp.kuleuven.be` at the top before you type your password.

**Update:** when there is a new version, the app shows a bar at the top. Click it, and the app downloads the new version, closes, installs it and opens again. You can also look for one in **Settings**. From version 0.2.7 or older, close the app and install the newest version the same way as above. Your saved files stay.

**Remove:** click **Settings > Erase all my data** in the app. Then remove it in Windows under **Settings > Apps**.

<details><summary>Check that your download is the right file (optional)</summary>

Run `Get-FileHash Toledo-solution.msi` in PowerShell in your Downloads folder, and compare the result with `Toledo-solution.msi.sha256` at the [latest release](../../releases/latest).

</details>

![A course next to the list of courses](docs/course.png)

The courses in this picture are made up.

This is a temporary solution, for as long as Toledo has problems.

**The first time is slow.** The app then loads your courses, and KU Leuven's archive takes its time. What it loaded stays on your own computer, so after that it is fast.

## What it does

- **Toledo**: your courses, files, announcements, grades and deadlines, and what's new
- **Without internet**: saves the files of your courses on your computer. Videos too, if you turn that on. You can also save lesson recordings. On your own computer they are in your **Videos** folder, in **Lukas Demarsin's Toledo solution**, with a folder for each course. **Open folder** in a course shows its saved files there too. You can also copy a recording as an MP4 file, to paste it somewhere else. Only share a recording with someone who may see it.
- **When Toledo is down**: opens KU Leuven's temporary archive, if there is one
- **Exams**: your schedule from KU Loket, with a countdown
- **KU Loket** with the same login
- **Reminders** as Windows notifications, if you turn them on

## Is it safe?

**Your password.** You type it on KU Leuven's own page, in Microsoft's browser part of Windows. The app doesn't read or store it.

**Your login.** After you log in, KU Leuven gives the app a cookie, like it does to a browser. The app only sends it back to KU Leuven's own addresses, over an encrypted connection. On your own computer it is stored encrypted with your Windows account.

**Your courses and grades.** They go from KU Leuven straight to your computer. There is no server of this app, no account, no advertising and no tracking. The makers can't see anything.

**What stays on your computer.** Everything is in `%LOCALAPPDATA%\ToledoSolution`. Saved files, grades and announcements are not encrypted there, so anyone who can use your Windows account can open them. Lock your screen, and don't let others use your account.

**When something goes wrong.** The app notes the kind of error and the place in its code in `errors.txt` in that folder, without your data. It sends it to nobody. You can add it when you report a problem.

**A shared computer.** Choose **Others use it too**. When you close the app, it erases your login and everything it saved. If the computer stops while the app is open, it erases that the next time the app starts. Files that you saved somewhere else yourself, such as in Downloads, stay. So does everything that is already in your Videos folder.

**Files from Toledo.** They get the same mark as files from the internet, so Word opens them protected. The app never starts programs or scripts that are in a course. It only shows you where they are.

**Which sites the app contacts.** KU Leuven, Kaltura (the video service that KU Leuven uses) for lesson recordings, and GitHub to see if there is a newer version, and to download it when you click to update. The app only installs a file that matches the checksum GitHub gives for it. A page from KU Leuven can load things from other sites, just like in a browser. The browser part is Microsoft's, and like Edge it checks with Microsoft whether an address is known to be dangerous.

**Being kind to Toledo.** The app saves one file at a time with a pause in between, checks each course at most once a day, and stops when Toledo is too busy. It never downloads from KU Leuven's temporary archive by itself.

**What nobody can promise.** KU Leuven can change its sites, and then something can stop working or show the wrong thing. For what really matters, such as the hour of an exam or a deadline, check Toledo or KU Loket itself.

Found a safety problem? See [SECURITY.md](SECURITY.md).

## Change it yourself

With Java 21: `./gradlew run` starts the app on Windows, `./gradlew test` tests it, and `./gradlew packageMsi` makes the installer. The tests use a pretend KU Leuven on your own computer, so they never touch the real sites. The name and version of the app are in `gradle.properties`. For a release, raise `appVersion` there and push a tag with the same version, such as `v0.2.5`. GitHub then builds, tests and publishes the installer.

- `data/` reads Toledo and KU Loket, and stores things on the computer
- `web/` shows KU Leuven's pages with WebView2, and holds the login
- `ui/` has the screens
- `Main.kt` starts it all

Never put real course files, names, student numbers, cookies or calendar links in the code, the tests, a picture or an issue. The build checks every library against `gradle/verification-metadata.xml`. After you change one, run `./gradlew --write-verification-metadata sha256 test createDistributable` and look at what changed.
