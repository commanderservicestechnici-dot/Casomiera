# Časomiera 1.2.0

Android časovač a evidencia stolových hier, najmä Rummikub. Slovenské a maďarské rozhranie.

## Časomiera
- 2–20 hráčov, mená, poradie, typ hlasu; čas 10–600 sekúnd (predvolene 60).
- Ťuknutie na veľkú časomieru dokončí ťah bez trestu. Pri nule sa pripíše trest (predvolene 5), zaznie alarm a čas stojí na nule pri pôvodnom hráčovi. Až tlačidlo Pokračovať spustí čas ďalšieho hráča.
- Porušenie pravidiel počas aktívneho ťahu jedným ťuknutím pripíše 15 bodov (nastaviteľné). Čas ďalej beží.
- Hlasové odpočítavanie od nastavenej hranice (0 = vypnuté), voliteľné samostatné hlasové upozornenia napr. 30, 15, 10 sekúnd.
- Pauza, zvuk, farebná signalizácia, stále svietiaca obrazovka, možnosť vrátiť posledný ručne ukončený ťah, pokiaľ po ňom nebola zapísaná ďalšia udalosť.
- Bočné potiahnutie alebo spodné záložky: časomiera, body, história, štatistika. Mimo časomiery čas stojí; po návrate pokračuje ručne.

## Výsledky a štatistika
- Body za kamene, čas, porušenie a ručne pridané body sa evidujú oddelene. Kliknutím na koniec kola sa zadáva zvyšok kameňov.
- Práve jeden hráč s nulou za kamene je víťaz kola, nezávisle od trestov. Ak zostane viac než jedno pole prázdne, treba doplniť hodnoty; pri nejednoznačnom výsledku vyberte víťaza alebo možnosť bez víťaza. Najnižší kumulatívny súčet vedie celú hru.
- História jednotlivých kôl, detail zaznamenaných trestov s časom, úprava výsledku kola a odstránenie omylom zaznamenanej bodovej udalosti. Ďalšie kolo zachová body; Nová hra archivuje starú hru a vynuluje skóre.
- Štatistika aktuálnej hry aj všetkých uložených hier: odohrané a vyhrané kolá, úspešnosť, priemerný a najrýchlejší ťah, čas na kolo, celkový aktívny čas, tresty. Čas neobsahuje prestávky ani čakanie na potvrdenie po nule. Dlhodobá štatistika spája hráčov podľa mena (bez rozdielu veľkých a malých písmen).
- Históriu a nastavenia možno vyexportovať ako JSON a obnoviť z neho, napr. pred odinštalovaním testovacej verzie. Import nahradí aktuálne dáta.
- Z predošlej verzie sa pri kompatibilnej aktualizácii prenesú uložené súčty ako staré body. Neexistujúce staré údaje o ťahoch a víťazoch sa nevymýšľajú.

## Hlasy
Muž → ženský hlas, žena → mužský hlas, chlapec → veselší vyšší hlas, dievča → hlboký komický hlas. Skutočný hlas závisí od nainštalovaných offline hlasov Androidu; je možné ich vybrať a vyskúšať. Nejde o imitáciu konkrétnej postavy. Bez hlasu zaznie pípnutie.

## Zostavenie a aktualizácie
Android 8.0 (API 26) alebo novší. JDK 17, Android SDK 35, Gradle 8.9, AGP 8.7.3. 
- GitHub Actions **Build Android APK** spúšťa testy a vytvára APK artefakt.
- Bez podpisových tajomstiev vytvára testovacie debug APK. Medzi jednotlivými CI debug APK nemusí byť podpis zhodný. Pred odinštalovaním verzie 1.2 a vyššej exportujte zálohu.
- Pre stabilné aktualizácie musí majiteľ repozitára vytvoriť trvalý vlastný podpisový keystore a bezpečne nastaviť v GitHub Actions secrets: `CASOMIERA_KEYSTORE_BASE64`, `CASOMIERA_STORE_PASSWORD`, `CASOMIERA_KEY_ALIAS`, `CASOMIERA_KEY_PASSWORD`. Keystore a heslá sa nikdy neukladajú do zdrojového kódu. Uchovávajte bezpečnú zálohu kľúča.
- Po nakonfigurovaní podpisu workflow zostaví release APK a zverejní ho v GitHub Releases. Aplikácia kontroluje vydania pri otvorení a na požiadanie; sťahuje len APK z tohto repozitára, overí názov balíka, vyššiu verziu a certifikát. Inštalácia vyžaduje súhlas používateľa a povolenie Androidu. Kontrola vydania neposiela údaje o hráčoch.
- Na prvý prechod z debug APK na trvalo podpísaný release treba odinštalovať starú aplikáciu, ak podpisy nie sú zhodné.

## Testy
`javac -d test-output app/src/main/java/sk/casomiera/app/{TurnClock,ScoreBoard,GameBook}.java tests/{TurnClockTest,ScoreBoardTest,GameBookTest}.java`
Spustite `java -cp test-output sk.casomiera.app.TurnClockTest`, `ScoreBoardTest` a `GameBookTest` (rovnaký balík).
Testy zahŕňajú odpočítavanie, pauzu, čakanie na nule, žiadny dvojitý trest, ukončenie a vrátenie ťahu, bodovanie, výhry, opravy, štatistiku a archiváciu. Android rozhranie, TTS, dotykové gestá a reálnu inštaláciu treba skúšať na zariadení.
