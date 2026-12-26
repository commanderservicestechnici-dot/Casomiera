# Časomiera 1.1.0

Android časovač a bodovanie pre stolové a spoločenské hry. Určený na používanie na stole, nie ako systémový alarm na pozadí.

## Hra
- 2 až 20 hráčov: mená, poradie (šípky) a typ hráča. Nastavenia sa ukladajú lokálne.
- Nastaviteľný čas 10–600 sekúnd, predvolene 60.
- Zelená nad polovicou, žltá do polovice, oranžová do štvrtiny a červená v posledných 5 sekundách.
- Hlasové odpočítavanie 5–1, na nule alarm, vyslovenie nuly a meno ďalšieho hráča. Bez dostupného offline hlasu pípnutia 5–1 a alarm na konci.
- Ťuknutie na veľkú časomieru ukončí ťah bez trestu. Pri uplynutí času aktuálny hráč dostane 5 bodov, až potom sa spustí čas ďalšiemu hráčovi.
- Pauza/pokračovanie, vypnutie zvuku, stále svietiaca obrazovka počas hry. Pri opustení aplikácie sa hra pozastaví.

## Bodovanie
- Každý začína od nuly. Nižší súčet bodov je lepší; poradie aj remízy sa prepočítavajú automaticky.
- Kedykoľvek potiahnite prstom doľava alebo doprava, prípadne stlačte Body. Časovač sa pozastaví; po návrate pokračuje ručne.
- Na konci kola stlačte Koniec kola, do polí pri hráčoch zadajte hodnotu zostávajúcich kameňov a pripočítajte body; hráč bez kameňov zadá 0. Tresty za čas sú už zahrnuté, netreba ich zadávať.
- Zobrazí sa víťaz (pri zhode víťazi). Posledné manuálne pripočítanie možno vrátiť a opätovne opraviť. Hráči môžu pokračovať ďalším kolom so zachovanými celkovými bodmi alebo začať novú hru s nulovými bodmi.
- Mená, skóre, stav kola a rozpracované body sa ukladajú. Po opätovnom otvorení sa zobrazí bodovanie a časovač zostane pozastavený.
- Slovenské a maďarské rozhranie a hlasové hlásenia, podľa dostupných offline hlasov Androidu.

## Hlasové profily
Muž → ženský hlas, žena → mužský hlas, chlapec → veselší vyšší hlas, dievča → hlboký komický hlas. Android neposkytuje spoľahlivý štandardný údaj o pohlaví hlasu, preto je v nastaveniach výber konkrétneho nainštalovaného hlasu a skúška. Bez označených hlasov sa používa úprava výšky lokálneho hlasu. Hlboký hlas je všeobecný komický efekt, nie presná imitácia filmovej postavy.

Ak nefunguje reč, nainštalujte si v Android nastaveniach prevodu textu na reč slovenský alebo maďarský offline hlas. Mená nie sú posielané na server aplikácie. Aplikácia nepoužíva internetové hlasy.

## Zostavenie
Android 8.0 (API 26) alebo novší. Projekt nevyžaduje externé knižnice.
- JDK 17, Android SDK 35, Gradle 8.9, Android Gradle Plugin 8.7.3.
- Android Studio: otvorte koreň projektu a spustite aplikáciu.
- Príkazový riadok: `gradle :app:assembleDebug`.
- GitHub Actions: workflow **Build Android APK** zostaví testovaciu APK a uloží ju do Artifacts. Stiahnite ZIP s APK na stránke výsledku konkrétneho behu Actions.
- Debug APK je určená na testovanie; kľúč generovaný na novom CI runneri nie je stabilný. Pre aktualizácie a distribúciu použite vlastný trvalý podpisový kľúč.

## Testy
`javac -d test-output app/src/main/java/sk/casomiera/app/{TurnClock,ScoreBoard}.java tests/{TurnClockTest,ScoreBoardTest}.java`
`java -cp test-output sk.casomiera.app.TurnClockTest`
`java -cp test-output sk.casomiera.app.ScoreBoardTest`

Testy kontrolujú odpočítavanie, limit, nasledujúceho hráča, opakovanie poradia, pozastavenie a pokračovanie, automatické tresty, ručné sčítanie bodov, vrátenie bodov, remízy a obnovenie stavu. Hlas, dotykové gestá a vizuálne rozhranie je potrebné vyskúšať na telefóne.
