# Časomiera 1.0.0

Android časovač pre stolové a spoločenské hry. Určený na používanie na stole, nie ako systémový alarm na pozadí.

## Funkcie
- 2 až 20 hráčov: mená, poradie (šípky) a typ hráča. Nastavenia sa ukladajú lokálne.
- Nastaviteľný čas 10–600 sekúnd, predvolene 60.
- Zelená nad polovicou, žltá do polovice, oranžová do štvrtiny a červená v posledných 5 sekundách.
- Hlasové odpočítavanie 5–1, na nule alarm, vyslovenie nuly a meno ďalšieho hráča. Bez dostupného offline hlasu pípnutia 5–1 a alarm na konci.
- Tlačidlo ĎALŠÍ HRÁČ aj pred vypršaním času; automatické opakovanie poradia.
- Pauza/pokračovanie, vypnutie zvuku, stále svietiaca obrazovka počas hry. Pri opustení aplikácie sa hra pozastaví; po návrate pokračuje ručne.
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
`javac -d test-output app/src/main/java/sk/casomiera/app/TurnClock.java tests/TurnClockTest.java`
`java -cp test-output sk.casomiera.app.TurnClockTest`

Testy kontrolujú odpočítavanie, limit, nasledujúceho hráča, opakovanie poradia, pozastavenie a pokračovanie. Hlas, alarm a vizuálne rozhranie je potrebné vyskúšať na telefóne.
