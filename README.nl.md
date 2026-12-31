# Lukas Demarsin's Toledo solution

[English](README.md)

Je vakken op Toledo en je examens in één Windows-app, voor studenten van KU Leuven. In het Nederlands, Engels en Frans.

**Dit is geen officiële app van KU Leuven.** KU Leuven heeft de app niet gemaakt, controleert hem niet en kan je er niet mee helpen.

## Installeren

### [⬇ Download de app voor Windows](https://github.com/203600/lukas-demarsins-toledo-solution/releases/latest/download/Toledo-solution.msi)

Je hebt Windows 10 of 11 nodig. Je hoeft geen beheerder te zijn. De groene knop **Code** op deze pagina heb je niet nodig: die geeft enkel de broncode.

1. **Download.** Klik op de link hierboven. Je browser zet **Toledo-solution.msi** (ongeveer 110 MB) in je map **Downloads**.
   - *Houdt je browser het bestand tegen?* Dat gebeurt bij nieuwe programma's die nog maar weinig mensen gedownload hebben. Open de lijst met downloads met **Ctrl+J** om te zien waarom. Staat er dat het bestand ongebruikelijk of niet geverifieerd is, dan kun je daar kiezen om het te behouden. Staat er **virus** of **malware**, verwijder het bestand dan en [laat het ons weten](../../issues).
2. **Open het bestand.** Dubbelklik in Downloads op **Toledo-solution.msi**.
   - *Zegt Windows "Uw pc is beschermd door Windows"?* Klik op **Meer informatie** en dan op **Toch uitvoeren**. Windows toont dit omdat de app geen betaald certificaat heeft dat zegt wie hem gemaakt heeft. Doe dit enkel met het bestand van deze pagina.
3. **Doorloop de installatie.** Ze is in het Engels. Laat de map zoals ze is en klik op **Next** tot je **Install** ziet. Klik daarop en dan op **Finish**.
4. **Start de app.** Dubbelklik op je bureaublad op **Lukas Demarsin's Toledo solution**. De app staat ook in het menu Start.
5. **Zeg wie de computer gebruikt.** Kies **Alleen ik gebruik hem** of **Anderen gebruiken hem ook**. Op een gedeelde computer wordt alles gewist als je de app sluit.
6. **Log in.** Klik op **Inloggen met KU Leuven**. Kijk na of er bovenaan `https://idp.kuleuven.be` staat voor je je wachtwoord typt.

**Nieuwe versie:** is er een nieuwe versie, dan toont de app bovenaan een balk. Klik erop, en de app downloadt de nieuwe versie, sluit, installeert ze en opent opnieuw. Je kunt er ook zelf naar zoeken bij **Instellingen**. Heb je versie 0.2.7 of ouder, sluit dan de app en installeer de nieuwste versie op dezelfde manier als hierboven. Je bewaarde bestanden blijven staan.

**Verwijderen:** klik in de app op **Instellingen > Wis al mijn gegevens**. Verwijder hem daarna in Windows bij **Instellingen > Apps**.

![Een vak naast de lijst met vakken](docs/course.png)

De vakken op deze foto zijn verzonnen.

Dit is een tijdelijke oplossing, voor zolang Toledo problemen heeft.

**De eerste keer is traag.** De app laadt dan je vakken, en het archief van KU Leuven heeft tijd nodig. Wat geladen is, blijft op je eigen computer staan. Daarna gaat het snel.

## Wat de app doet

- **Toledo**: je vakken, bestanden, aankondigingen, punten en deadlines, en wat er nieuw is
- **Zonder internet**: bewaart de bestanden van je vakken op je computer. Ook video's, als je dat aanzet. Je kunt ook lesopnames bewaren. Op je eigen computer staan ze in je map **Video's**, in **Lukas Demarsin's Toledo solution**, met een map per vak. Met **Map openen** in een vak zie je daar ook de bewaarde bestanden van dat vak. Je kunt een opname ook kopiëren als mp4-bestand, om het ergens anders te plakken. Deel een opname alleen met iemand die ze mag zien.
- **Als Toledo plat ligt**: opent het tijdelijke archief van KU Leuven, als dat er is
- **Examens**: je rooster uit KU Loket, met hoelang je nog hebt
- **KU Loket** met dezelfde login
- **Herinneringen** als meldingen van Windows, als je ze aanzet

## Is het veilig?

**Je wachtwoord.** Dat typ je op de pagina van KU Leuven zelf, in het browserdeel van Windows. De app leest of bewaart het niet.

**Je login.** Na het inloggen geeft KU Leuven de app een cookie, net als aan een browser. De app stuurt die alleen terug naar adressen van KU Leuven, over een versleutelde verbinding. Op je eigen computer staat hij versleuteld met je Windows-account.

**Je vakken en punten.** Die gaan rechtstreeks van KU Leuven naar jouw computer. De app heeft geen server, geen account, geen reclame en geen tracking. De makers zien niets.

**Wat op je computer blijft.** Alles staat in `%LOCALAPPDATA%\ToledoSolution`. Bewaarde bestanden, punten en aankondigingen zijn daar niet versleuteld, dus wie je Windows-account kan gebruiken, kan ze openen. Vergrendel je scherm en laat anderen je account niet gebruiken.

**Als er iets misgaat.** De app noteert het soort fout en de plaats in de code in `errors.txt` in die map, zonder je gegevens. Ze stuurt dat naar niemand. Je kunt het toevoegen als je een probleem meldt.

**Een gedeelde computer.** Kies **Anderen gebruiken hem ook**. Als je de app sluit, wist hij je login en alles wat hij bewaarde. Valt de computer uit terwijl de app open is, dan wist hij dat zodra de app opnieuw start. Bestanden die je zelf ergens anders bewaarde, zoals in Downloads, blijven staan. Dat geldt ook voor alles wat al in je map Video's staat.

**Bestanden van Toledo.** Ze krijgen hetzelfde merkteken als bestanden van het internet, zodat Word ze beveiligd opent. De app start nooit programma's of scripts uit een vak. Hij toont enkel waar ze staan.

**Met welke sites de app praat.** KU Leuven, Kaltura (de videodienst die KU Leuven gebruikt) voor lesopnames, en GitHub om te zien of er een nieuwere versie is, en om die te downloaden als je klikt om te updaten. De app installeert enkel een bestand dat klopt met de controlesom die GitHub ervoor geeft. Een pagina van KU Leuven kan dingen van andere sites laden, net als in een browser. Het browserdeel is van Microsoft, en kijkt net als Edge bij Microsoft na of een adres gevaarlijk is.

**Toledo sparen.** De app bewaart één bestand tegelijk met een pauze ertussen, kijkt elk vak hoogstens een keer per dag na, en stopt als Toledo het te druk heeft. Uit het tijdelijke archief van KU Leuven downloadt hij nooit iets uit zichzelf.

**Wat niemand kan beloven.** KU Leuven kan zijn sites veranderen, en dan kan iets niet meer werken of verkeerd staan. Kijk belangrijke dingen, zoals het uur van een examen of een deadline, altijd na op Toledo of KU Loket zelf.

Heb je een veiligheidsprobleem gevonden? Lees [SECURITY.md](SECURITY.md) (in het Engels).
