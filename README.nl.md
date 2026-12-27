# Lukas Demarsin's Toledo solution

[English](README.md)

Toledo, je lessenrooster en je examens in één Windows-app, voor studenten van KU Leuven. In het Nederlands, Engels en Frans.

**Dit is geen officiële app van KU Leuven.** KU Leuven heeft de app niet gemaakt, controleert hem niet en kan je er niet mee helpen.

![Een vak naast de lijst met vakken](docs/course.png)

![Een week in de agenda](docs/week.png)

De vakken op deze foto's zijn verzonnen.

## Wat de app doet

- **Toledo**: je vakken, bestanden, aankondigingen, punten en deadlines, en wat er nieuw is
- **Zonder internet**: bewaart de bestanden van je vakken op je computer. Ook video's, als je dat aanzet.
- **Als Toledo plat ligt**: opent het tijdelijke archief van KU Leuven, als dat er is
- **Agenda**: een week met je lessen, deadlines en wat je zelf toevoegt
- **Examens**: je rooster uit KU Loket, met hoelang je nog hebt
- **Bibliotheken**: hoe druk het er is, en een plaats reserveren
- **Printen, Mail en KU Loket** met dezelfde login
- **Herinneringen** als meldingen van Windows, als je ze aanzet

## Installeren

Je hebt Windows 10 of 11 nodig, 64-bit.

1. Download **Toledo-solution.msi** bij de [nieuwste versie](../../releases/latest).
2. Open het bestand. Windows kan zeggen: **"Uw pc is beschermd door Windows"**. Dat komt omdat de app geen betaald certificaat heeft dat Windows vertelt wie hem gemaakt heeft. Windows zegt dit bij elk programma zonder certificaat, dus ga enkel verder als je het bestand van deze pagina hebt: klik op **Meer informatie** en dan op **Toch uitvoeren**.
3. Open de app via het menu Start en zeg of je de computer deelt.
4. Klik op **Inloggen met KU Leuven**. De loginpagina is die van KU Leuven zelf. Kijk na of er bovenaan `https://idp.kuleuven.be` staat voor je je wachtwoord typt.

Je hoeft geen beheerder te zijn. Voor een nieuwe versie installeer je het nieuwe bestand over het oude. Wil je de app weg? Klik eerst op **Instellingen > Wis al mijn gegevens** en verwijder hem dan in Windows bij Instellingen > Apps.

## Is het veilig?

**Je wachtwoord.** Dat typ je op de pagina van KU Leuven zelf, in het browserdeel van Windows. De app leest of bewaart het niet.

**Je login.** Na het inloggen geeft KU Leuven de app een cookie, net als aan een browser. De app stuurt die alleen terug naar adressen van KU Leuven, over een versleutelde verbinding. Op je eigen computer staat hij versleuteld met je Windows-account.

**Je vakken en punten.** Die gaan rechtstreeks van KU Leuven naar jouw computer. De app heeft geen server, geen account, geen reclame en geen tracking. De makers zien niets.

**Wat op je computer blijft.** Alles staat in `%LOCALAPPDATA%\ToledoSolution`. Bewaarde bestanden, punten en aankondigingen zijn daar niet versleuteld, dus wie je Windows-account kan gebruiken, kan ze openen. Vergrendel je scherm en laat anderen je account niet gebruiken.

**Als er iets misgaat.** De app noteert het soort fout en de plaats in de code in `errors.txt` in die map, zonder je gegevens. Ze stuurt dat naar niemand. Je kunt het toevoegen als je een probleem meldt.

**Een gedeelde computer.** Kies **Anderen gebruiken hem ook**. Als je de app sluit, wist hij je login en alles wat hij bewaarde. Valt de computer uit terwijl de app open is, dan wist hij dat zodra de app opnieuw start. Bestanden die je zelf ergens anders bewaarde, zoals in Downloads, blijven staan.

**Bestanden van Toledo.** Ze krijgen hetzelfde merkteken als bestanden van het internet, zodat Word ze beveiligd opent. De app start nooit programma's of scripts uit een vak. Hij toont enkel waar ze staan.

**Met welke sites de app praat.** KU Leuven, de agendalink uit je KU Loket voor je lessenrooster, en GitHub om te zien of er een nieuwere versie is. Mail opent Outlook van Microsoft. Een pagina van KU Leuven kan dingen van andere sites laden, net als in een browser. Het browserdeel is van Microsoft, en kijkt net als Edge bij Microsoft na of een adres gevaarlijk is.

**Toledo sparen.** De app bewaart één bestand tegelijk met een pauze ertussen, kijkt elk vak hoogstens een keer per dag na, en stopt als Toledo het te druk heeft. Uit het tijdelijke archief van KU Leuven downloadt hij nooit iets uit zichzelf.

**Wat niemand kan beloven.** KU Leuven kan zijn sites veranderen, en dan kan iets niet meer werken of verkeerd staan. Kijk belangrijke dingen, zoals het uur van een examen of een deadline, altijd na op Toledo of KU Loket zelf.

Heb je een veiligheidsprobleem gevonden? Lees [SECURITY.md](SECURITY.md) (in het Engels).
