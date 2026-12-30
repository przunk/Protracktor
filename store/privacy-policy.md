# Protracktor privacy policy

Effective date: 2026-12-30
Updated: 2026-12-30

The app shows this same text under **Settings → About**.

## English

### Who is responsible

Protracktor is developed and published by Przunk, the developer identified on its Google Play store
listing. Privacy questions may be submitted through the support contact displayed on that listing or
at <https://github.com/przunk/protracktor/issues>.

### Summary

Protracktor has no accounts, advertising, analytics, marketing tracker or remote crash-reporting
service. The developer does not operate an application server and does not receive the user's
library, playlists or playback history.

Protracktor can contact independent music archives when the user chooses an online catalogue,
search or track. Those requests necessarily disclose normal network information to the archive,
and a live search sends the words entered by the user. Details are below.

### Information kept on the device

The application stores the following in its private application storage:

- folder access grants selected through Android's system document picker;
- file identifiers, paths and music metadata needed to build the local library;
- playlists, playback settings, last playback state and play history;
- downloaded catalogue indexes, the ASMA archive, the HVSC song-length database, cached tracks and the
  titles, authors and lengths read from them;
- a report of the app's last crash, if there was one: the app version, the Android version, the phone model and the place in the
  code. The app shows it so that the user can copy it; it sends it nowhere;
- temporary copies of files that the user explicitly chooses to share.

This information is used only to provide playback, browsing, history, sharing and session restore.
It is not sent to the developer.

Protracktor opts out of Android's system backup and of device-to-device transfer, so its private
data is not copied off the device by the operating system either. Uninstalling the app removes it.

### Network requests to independent archives

Only features chosen by the user contact the network. Depending on the action, Protracktor may
connect over HTTPS to:

- `modland.com` to download its catalogue index, the tracks you play, and those in a folder you
  open when **Cache folders ahead** is on (Settings; on Wi-Fi only unless you choose otherwise);
- `asma.atari.org` to download the ASMA collection;
- `amp.dascene.net` to download its catalogue index and the tracks you play, with any companion
  a format requires;
- `files.exotica.org.uk` to download the UnExoticA index and the game archives that hold its tunes;
- `modarchive.org` and `api.modarchive.org` to send a live search term and download a selected
  module;
- `deepsid.chordian.net` to download the SID song-length database of the High Voltage SID
  Collection, from DeepSID's copy of it;
- `raw.githubusercontent.com` to download song metadata and song lengths published by the
  audacious-uade-tools project, Modland's favourites list, and a song database used by the Amiga
  decoder;
- `svn.code.sf.net` to download the Atari ST replay routines published by the sc68 project;
- `gitlab.com` to download the Amiga replay routines published by the UADE project.

While a track plays, Protracktor also downloads what comes next from the same archives, so that it
can start without a wait: the next track of a playlist or folder, and up to three at a time in
**Random** or from the queue. This happens on any network and does not depend on **Cache folders
ahead**. These tracks are kept in the device's cache like the ones you play, and are not recorded
as played.

Like any direct web request, an archive receives the device's public IP address and technical HTTP
request data. The Mod Archive additionally receives the search words entered by the user. The
archives are independent third parties; their server logs, retention and policies are outside the
developer's control. Protracktor does not add an advertising identifier, account identifier,
precise location or analytics identifier to these requests.

Local playback and previously downloaded content remain usable without making these requests.

### Sharing

When the user chooses **Share the file**, **Share as audio**, **Share a link** or **Share with
Protracktor**, Protracktor sends the selected file, an audio file it makes from the selected tune on
the device, or a link, to the application chosen in Android's system share sheet. A *Share with
Protracktor* link points at the public web player and carries the tune's archive address and title.
This transfer happens only after that explicit action. The receiving application or service applies its own privacy policy. Temporary
share copies are removed after their retention window when Protracktor next performs cleanup; the
receiving application may keep its own copy.

### Feedback

**Settings → Feedback → Email** opens the user's email application with a message addressed to the
developer, prefilled with the app version, the Android version and the phone model (on the web
player: the page's build and the browser's user-agent string). Nothing is sent unless the user sends
it from that application, which shows the whole message first; the user can change or remove any of
it. **Group** opens the public Protracktor testers' group on Google Groups in a browser, under
Google's own privacy policy. Protracktor itself transmits nothing for either action.

### Floating playback controls

Floating controls optionally use Android's permission to display over other apps. The permission
is requested only when this feature is enabled. The panel controls Protracktor playback and
saves its position locally; it does not read the content of other apps or capture the screen.
Hiding the panel does not stop playback. The permission can be revoked in Android settings.

### Music alarms

Alarm schedules, selected titles/credits, recognition questions and prepared audio excerpts are
kept locally in private device-protected storage. This makes a configured alarm available after a
restart before the first unlock. An excerpt is up to 60 seconds, stored separately from the normal
music cache; deleting that cache does not remove alarm music. Remove it in Alarms → Music, or
uninstall the app. If an update disables the alarm feature, configuration and excerpts are retained;
schedules require explicit re-enabling when the feature returns. Alarm playback and answers are not sent to a server or added to music history.
Preparing music may read the selected local file or fetch it from its archive using the network
rules above; a scheduled alarm does not fetch music.

Android exact-alarm access allows waking at a selected time. Notification access shows the ringing
alert, full-screen access displays its challenge over the lock screen, and a bounded wake
lock keeps alarm playback running. Boot and time-change receivers restore future schedules. These
permissions do not give Protracktor access to other apps, screen contents or personal accounts.

### Sending to a web player

When the user scans the pairing code shown by a Protracktor web page and chooses **Send**, the app
sends the chosen queue — track titles, their archive addresses and the position in the queue — to
the address that code names. Tracks that exist only on the device are sent as files, up to 8 MB in
one transfer. Nothing is sent without that scan and that choice, and the receiving server is the one
running the page the user opened.

### The web player

Protracktor also has a web page: a second player that runs in a browser, served by whoever hosts
it — usually the user, on a machine of their own. The page keeps its playlists, play history,
bookmarked catalogue folders, the twenty most recent unique submitted searches, downloaded
catalogue indexes, retained music copies, an explicitly downloaded full ASMA archive and settings
in that browser's own storage, on that device. Recent-search
suggestions are matched locally; typing alone does not save a query. The page sends
nothing to the developer and has no analytics, advertising or account. For what the user browses,
downloads or plays it contacts `modland.com`, `asma.atari.org`,
`www.hvsc.de` for downloaded SID durations and, for song metadata the user downloads,
`raw.githubusercontent.com`, as the app does,
and those archives see the same requests described above. The server hosting the page sees the
requests for the page itself and whatever the app sends to it (above). Clearing the site's data in
the browser removes everything the page kept.

After playback is selected, the page may fetch upcoming tracks in advance and retain their bytes
locally. Opening a Modland author's folder can also prepare its files when the folder-download
policy permits. Wi-Fi only is the default; because the browser cannot establish whether a network
is unmetered, this choice pauses folder downloads with an explanation. Always explicitly enables
them; Off disables folder preparation. These folder choices do not disable preparation of upcoming
playback. Prepared files are not recorded as played. Retained music and the full ASMA download can
be removed separately in the page; browsers may also evict stored copies under their own rules.

Optional volume normalization measures music on this device, including prepared upcoming tracks,
without sending audio or measurements anywhere. It retains at most 512 derived loudness profiles,
identified by file content, filename, subsong, stereo choice and decoder revision. These statistics
are independent of History and retained music copies; clearing either does not remove the profiles.
Clearing the site's data removes them. Normalization does not change exported audio.

When supported, the page provides the current title, shared track summary, playback position and
locally generated format artwork to the browser's Media Session controls. This enables the
browser or operating system to display and control playback. No external cover service is used,
and Protracktor sends no listening report to the developer through this feature.

A public copy of the web page is served by GitHub Pages at `https://przunk.github.io/Protracktor/`.
GitHub receives the requests for that page under its own privacy statement. That copy has no
pairing service, so nothing an app sends ever reaches it.

### Retention and deletion

Local information remains until it is replaced, removed by an available application action,
cleared through Android's **App info → Storage & cache → Clear storage**, or removed when the app is
uninstalled. Android may clear cache files independently. Every downloaded catalogue index, the
song metadata and the replay routines can be deleted separately under **Settings → Storage**.

The developer holds no account record to delete. Requests concerning logs held by an independent
archive must be directed to that archive.

### Children

Protracktor is a general music utility for users aged 13 and over and is not designed for children
under 13. It does not knowingly collect children's personal information.

### Changes

This policy will be updated when the application's data handling changes. The effective date above
identifies the current version.

## Polski

### Administrator

Protracktor jest rozwijany i publikowany przez Przunk — dewelopera wskazanego na stronie aplikacji
w Google Play. Pytania dotyczące prywatności można wysłać na adres pomocy widoczny na tej stronie
albo przez <https://github.com/przunk/protracktor/issues>.

### Podsumowanie

Protracktor nie ma kont, reklam, analityki, trackerów marketingowych ani zdalnego systemu
raportowania awarii. Deweloper nie prowadzi serwera aplikacji i nie otrzymuje biblioteki, playlist
ani historii odtwarzania użytkownika.

Gdy użytkownik wybierze katalog online, wyszukiwanie albo utwór, Protracktor może połączyć się z
niezależnym archiwum muzycznym. Takie żądanie przekazuje archiwum zwykłe informacje sieciowe, a
wyszukiwanie na żywo również wpisane słowa. Szczegóły znajdują się niżej.

### Informacje przechowywane na urządzeniu

Aplikacja zapisuje w swojej prywatnej pamięci:

- uprawnienia do folderów wybranych przez systemowy selektor dokumentów Androida;
- identyfikatory i ścieżki plików oraz metadane muzyczne potrzebne do biblioteki;
- playlisty, ustawienia odtwarzania, ostatni stan odtwarzacza i historię;
- indeksy katalogów, archiwum ASMA, bazę długości HVSC, pobrane utwory oraz odczytane z nich tytuły,
  autorów i długości;
- raport o ostatniej awarii aplikacji, jeśli się zdarzyła: wersję aplikacji, wersję Androida, model telefonu i miejsce w
  kodzie. Aplikacja pokazuje go, żeby użytkownik mógł go skopiować; nigdzie go nie wysyła;
- tymczasowe kopie plików, które użytkownik wyraźnie wybrał do udostępnienia.

Dane te służą wyłącznie do odtwarzania, przeglądania, historii, udostępniania i przywracania sesji.
Nie są wysyłane do dewelopera.

Protracktor rezygnuje z systemowej kopii zapasowej Androida i z przenoszenia danych między
urządzeniami, więc jego prywatne dane nie są kopiowane poza urządzenie także przez system.
Odinstalowanie aplikacji je usuwa.

### Połączenia z niezależnymi archiwami

Sieć jest używana tylko przez funkcje wybrane przez użytkownika. Zależnie od działania Protracktor
może łączyć się przez HTTPS z:

- `modland.com`, aby pobrać indeks, odtwarzane utwory oraz utwory z otwartego folderu, gdy
  włączone jest **Pobieraj foldery z wyprzedzeniem** (Ustawienia; domyślnie tylko przez Wi-Fi);
- `asma.atari.org`, aby pobrać kolekcję ASMA;
- `amp.dascene.net`, aby pobrać indeks i odtwarzane utwory wraz z plikami towarzyszącymi, których
  wymaga format;
- `files.exotica.org.uk`, aby pobrać indeks UnExoticA i archiwa gier zawierające jej utwory;
- `modarchive.org` i `api.modarchive.org`, aby wysłać wpisane hasło i pobrać wybrany moduł;
- `deepsid.chordian.net`, aby pobrać bazę długości utworów SID z High Voltage SID Collection,
  z kopii tej kolekcji w serwisie DeepSID;
- `raw.githubusercontent.com`, aby pobrać metadane i długości utworów publikowane przez projekt
  audacious-uade-tools, listę ulubionych Modlandu oraz bazę utworów używaną przez dekoder Amigi;
- `svn.code.sf.net`, aby pobrać procedury odtwarzające Atari ST publikowane przez projekt sc68;
- `gitlab.com`, aby pobrać procedury odtwarzające Amigi publikowane przez projekt UADE.

Podczas odtwarzania Protracktor pobiera też z tych samych archiwów to, co zagra następne, żeby
zaczęło się bez czekania: kolejny utwór playlisty albo folderu, a w **Losuj** i z kolejki do trzech
utworów naraz. Dzieje się to w każdej sieci i nie zależy od ustawienia **Pobieraj foldery z
wyprzedzeniem**. Te utwory trafiają do pamięci podręcznej urządzenia tak samo jak odtwarzane i nie
są zapisywane jako odsłuchane.

Jak przy każdym bezpośrednim żądaniu internetowym, archiwum otrzymuje publiczny adres IP urządzenia
i techniczne dane HTTP. The Mod Archive otrzymuje również wpisane słowa wyszukiwania. Archiwa są
niezależnymi podmiotami; ich logi, retencja i zasady pozostają poza kontrolą dewelopera. Protracktor
nie dodaje do żądań identyfikatora reklamowego, identyfikatora konta, dokładnej lokalizacji ani
identyfikatora analitycznego.

Lokalne odtwarzanie i wcześniej pobrane materiały działają bez wykonywania tych żądań.

### Udostępnianie

Po wybraniu **Udostępnij plik**, **Udostępnij jako audio**, **Udostępnij link** lub **Udostępnij przez
Protracktor** Protracktor przekazuje wybrany plik, plik audio utworzony na urządzeniu z wybranego
utworu albo odnośnik aplikacji wskazanej w systemowym arkuszu udostępniania Androida. Odnośnik
*Udostępnij przez Protracktor* prowadzi do publicznego odtwarzacza w przeglądarce i zawiera adres
utworu w archiwum oraz jego tytuł. Transfer następuje tylko po takim działaniu użytkownika. Aplikacja lub usługa odbierająca stosuje własną politykę
prywatności. Tymczasowe kopie są usuwane po okresie retencji podczas kolejnego sprzątania przez
Protracktor; odbiorca może zachować własną kopię.

### Opinie i zgłoszenia

**Ustawienia → Opinie i zgłoszenia → E-mail** otwiera aplikację pocztową użytkownika z wiadomością do
twórcy, wstępnie uzupełnioną o wersję aplikacji, wersję Androida i model telefonu (w odtwarzaczu w
przeglądarce: wersję strony i identyfikator przeglądarki). Nic nie zostaje wysłane, dopóki
użytkownik sam nie wyśle wiadomości z tej aplikacji, która najpierw pokazuje jej całą treść; każdą
część można zmienić lub usunąć. **Grupa** otwiera w przeglądarce publiczną grupę testerów
Protracktora w Google Groups, na zasadach polityki prywatności Google. Sam Protracktor w żadnym z
tych przypadków niczego nie przesyła.

### Pływające przyciski odtwarzania

Pływające przyciski opcjonalnie korzystają z uprawnienia Androida do wyświetlania nad innymi
aplikacjami. Prośba o zgodę pojawia się tylko przy włączaniu tej funkcji. Panel steruje
odtwarzaniem Protracktora i zapamiętuje swoją pozycję na urządzeniu; nie odczytuje zawartości
innych aplikacji ani nie przechwytuje ekranu. Ukrycie panelu nie zatrzymuje muzyki. Uprawnienie
można cofnąć w ustawieniach Androida.

### Muzyczny budzik

Godziny alarmów, wybrane tytuły i autorzy, pytania oraz przygotowane fragmenty dźwięku pozostają
lokalnie w prywatnej pamięci dostępnej przed pierwszym odblokowaniem telefonu po restarcie.
Fragment trwa do 60 sekund i jest przechowywany osobno od zwykłej pamięci podręcznej muzyki;
wyczyszczenie cache go nie usuwa. Można go usunąć w Budzik → Muzyka lub odinstalować aplikację.
Jeśli aktualizacja wyłączy funkcję budzika, konfiguracja i fragmenty pozostają zapisane;
po przywróceniu funkcji alarmy wymagają ponownego włączenia.
Odtwarzanie alarmu i odpowiedzi nie są wysyłane na serwer ani dodawane do historii muzyki.
Przygotowanie utworu może odczytać wybrany plik lokalny lub pobrać go z archiwum zgodnie z zasadami
sieciowymi powyżej; zaplanowany alarm nie pobiera muzyki.

Dostęp do dokładnych alarmów pozwala obudzić aplikację o wybranej godzinie. Powiadomienia pokazują
alert budzika, dostęp pełnoekranowy pokazuje zagadkę nad blokadą ekranu, a ograniczona
czasowo blokada uśpienia podtrzymuje odtwarzanie. Odbiorniki restartu i zmiany czasu przywracają
przyszłe alarmy. Te uprawnienia nie dają dostępu do innych aplikacji, zawartości ekranu ani kont.

### Wysyłanie do odtwarzacza w przeglądarce

Gdy użytkownik zeskanuje kod parowania wyświetlony przez stronę Protracktora i wybierze **Wyślij**,
aplikacja wysyła wybraną kolejkę — tytuły utworów, ich adresy w archiwach i miejsce w kolejce — pod
adres zapisany w tym kodzie. Utwory, które istnieją tylko na urządzeniu, są wysyłane jako pliki, do
8 MB w jednym przesłaniu. Bez tego skanu i tego wyboru nic nie jest wysyłane, a odbiorcą jest serwer
obsługujący stronę otwartą przez użytkownika.

### Odtwarzacz w przeglądarce

Protracktor ma też stronę internetową: drugi odtwarzacz działający w przeglądarce, udostępniany
przez tego, kto go hostuje — zwykle przez samego użytkownika, na jego własnym komputerze. Strona
przechowuje swoje playlisty, historię odtwarzania, zakładki folderów katalogów, dwadzieścia ostatnich
unikalnych wyszukiwań, pobrane indeksy katalogów, zachowane kopie muzyki, pobrane na wyraźne żądanie
pełne archiwum ASMA oraz ustawienia w pamięci tej przeglądarki, na tym urządzeniu. Podpowiedzi
wyszukiwania są dopasowywane lokalnie; samo pisanie nie zapisuje zapytania. Niczego nie wysyła do
twórcy i nie ma analityki, reklam ani
konta. Dla tego, co użytkownik przegląda, pobiera lub odtwarza, łączy się z `modland.com`,
`asma.atari.org`, `www.hvsc.de` dla pobieranych długości utworów SID
oraz — dla pobieranych metadanych utworów —
`raw.githubusercontent.com`, tak jak aplikacja, a te archiwa widzą te same zapytania, co
opisane wyżej. Serwer udostępniający stronę widzi zapytania o samą stronę oraz to, co aplikacja do
niego wysyła (wyżej). Wyczyszczenie danych witryny w przeglądarce usuwa wszystko, co strona
przechowywała.

Po wybraniu odtwarzania strona może pobierać kolejne utwory z wyprzedzeniem i zachowywać ich dane
lokalnie. Otwarcie folderu autora w Modlandzie może też przygotowywać jego pliki, jeśli pozwala na
to wybrana zasada pobierania folderów. Domyślne Wi-Fi only wstrzymuje takie pobieranie i wyjaśnia
powód, ponieważ przeglądarka nie potrafi potwierdzić, że sieć nie ma limitu danych. Always włącza
je na wyraźne życzenie; Off je wyłącza. Te opcje folderów nie wyłączają przygotowywania następnych
utworów wybranego odtwarzania. Przygotowane pliki nie są zapisywane jako odsłuchane. Zachowane kopie
muzyki i pełne archiwum ASMA można usunąć osobno na stronie; przeglądarka może też samodzielnie
usuwać przechowywane kopie według własnych zasad.

Opcjonalna normalizacja głośności mierzy muzykę na tym urządzeniu, także podczas przygotowywania
następnych utworów. Nie wysyła nigdzie dźwięku ani pomiarów. Zachowuje do 512 profili głośności,
rozróżnianych po danych i nazwie pliku, subsongu, miksie stereo oraz wersji dekodera. Te statystyki
są niezależne od historii i zachowanych kopii muzyki; usunięcie jednych lub drugich nie usuwa profili.
Usuwa je wyczyszczenie danych witryny. Normalizacja nie zmienia eksportowanego audio.

Jeśli przeglądarka to obsługuje, strona przekazuje tytuł, wspólny opis utworu, pozycję odtwarzania i
lokalnie utworzoną okładkę formatu do kontrolek Media Session przeglądarki. Pozwala to przeglądarce
lub systemowi wyświetlać i sterować odtwarzaniem. Nie korzysta z zewnętrznej usługi okładek, a
Protracktor nie przesyła przez tę funkcję raportu słuchania do autora.

Publiczna kopia strony jest udostępniana przez GitHub Pages pod adresem
`https://przunk.github.io/Protracktor/`. Zapytania o nią otrzymuje GitHub, zgodnie z własną polityką
prywatności. Ta kopia nie ma usługi parowania, więc nic, co wysyła aplikacja, do niej nie trafia.

### Retencja i usuwanie

Lokalne informacje pozostają do czasu zastąpienia, usunięcia przez dostępną funkcję aplikacji,
wyczyszczenia przez **App info → Storage & cache → Clear storage** albo odinstalowania aplikacji.
Android może niezależnie usuwać pliki pamięci podręcznej. Każdy pobrany indeks katalogu,
metadane utworów i procedury odtwarzające można usunąć osobno w **Settings → Storage**.

Deweloper nie przechowuje konta użytkownika ani rekordu, którego usunięcia można od niego zażądać.
W sprawie logów niezależnego archiwum należy kontaktować się z jego operatorem.

### Dzieci

Protracktor jest ogólnym narzędziem muzycznym dla osób od 13 roku życia i nie jest projektowany dla
dzieci poniżej 13 lat. Aplikacja świadomie nie zbiera danych osobowych dzieci.

### Zmiany

Polityka zostanie zaktualizowana, gdy zmieni się sposób przetwarzania danych przez aplikację. Data
obowiązywania powyżej wskazuje bieżącą wersję.
