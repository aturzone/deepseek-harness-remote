# OpenHub wave 1: summary for the owner

2026-12-31. English first, Persian below. Nothing of this was seen on a phone yet; that is the next step.

## The two questions you left to us

### Why can I not type a key on a plain `http` address?

When your phone talks to your computer over `http`, the words travel open, like a postcard. Anyone on the same Wi-Fi can read them. Over `https` they travel in a closed envelope.

A key for an AI provider is like a bank card. Whoever reads it can spend your money from anywhere, for months, and you would not notice. So OpenHub does **not** send such a key on a plain `http` address, and there is no "send anyway" button.

- **What still works on `http` at home:** everything else, such as sessions, messages and approvals. The app shows "not encrypted".
- **One honest weakness:** the sign-in of the computer itself also travels on that way. On a network you do not trust, use `https`.
- **What to do when you need to enter a key:** use an `https` address or a tunnel, or type it at the computer.
- **What changed:** the rule is the same as before. The message in the app now says the reason in plain words.

### Why are the DSH settings not on the phone?

DSH has only one way to read its settings: it sends **all of them at once**. Among them can be secret keys of plugins. If the phone asked, those keys would travel to it, even if the screen then hid them. Hiding is too late.

So the settings stay on the computer. What you change often is on the phone already: rights, models, presets, plugins, keys and schedules.

It opens again when DSH can send single settings, or when our own program on the computer (`openhubd`) can pick out the safe ones there. That is planned for M6 at the earliest.

## What else was decided

| Your answer | What it means now |
| --- | --- |
| 1. Left-out parts of OpenBot stay, for free | Ten issue texts and one epic are ready, with the label `priority/when-idle`. We take one when nothing else is ready to do |
| 2. The gateway may be designed now | A first draft of its protocol and a small test of Blood exist. No product code before M5 |
| 3. Send work from one agent to another | **Built.** In the options of a session: "Send to another agent". You write what to do, choose which answers or changes go with it, and choose the other session or a new one. You see the whole text, then press once. If something looks like a password, the app says which line and asks once more. Both sessions then link to each other. Pictures and files cannot be sent this way yet |
| 4. Links between computers in M6 | The plan is changed. OpenTunnel was studied, see below |
| 5. Alerts | First "Stay connected" (M3), later a push service of your choice (M4). No Google. No notification has an Allow or Deny button |
| 6. Characters and the status chart | **Built.** The chart on the Hub is a soft ring in six parts. Press a part and it comes forward; a small button gives it depth. Every session has its own little face: 6 bodies and 4 kinds of eyes, white until you choose. In "Appearance" you set body, eyes, surface, any colour and a name. The colour never tells a state; the pose does |

**OpenTunnel in short.** It gives your computer a web address that your phone reaches from anywhere, without an account. The company in the middle cannot simply read your traffic. But it owns the address, so in theory it could pretend to be your computer. We therefore add our own lock first: the phone learns your computer's key when you scan the code, and refuses anyone else. The service is young and had several bad days in December. It will be an extra way in, never the only one, and off until you turn it on.

**About alerts, honestly.** "Stay connected" shows a permanent notice and uses some battery. Xiaomi phones stop such apps unless you change two settings by hand, and the app cannot check them. Nobody can promise that an alert always arrives.

## Questions for you

1. May M5 include OpenTunnel as an extra path, after our own lock works? We suggest yes.
2. May we use your phone for a few nights to measure the battery? We need this before we build "Stay connected".
3. Six of the idle parts need a word from you before any code: wallet, customer records, email, marketplace, car, and other platforms. There is no hurry. The questions are in `DEFERRED.md`.

---

<div dir="rtl">

# خلاصه برای مالک، موج ۱

۱۰ دی ۱۴۰۵. هنوز هیچ‌کدام از این‌ها روی گوشی دیده نشده است؛ این قدم بعدی است.

## دو پرسشی که به ما سپردید

### چرا نمی‌توانم روی نشانی `http` معمولی کلید وارد کنم؟

وقتی گوشی با `http` با رایانه حرف می‌زند، نوشته‌ها مثل کارت‌پستال، باز فرستاده می‌شوند. هر کسی در همان وای‌فای می‌تواند آن‌ها را بخواند. با `https` همان نوشته‌ها در پاکت بسته می‌روند.

کلید یک سرویس هوش مصنوعی مثل کارت بانکی است. هر کس آن را بخواند، می‌تواند ماه‌ها و از هر جا از پول شما خرج کند، بی‌آن‌که متوجه شوید. برای همین OpenHub چنین کلیدی را روی `http` معمولی **نمی‌فرستد** و دکمه‌ای با عنوان «با این حال بفرست» هم ندارد.

- **چه چیزی روی `http` خانگی کار می‌کند:** همهٔ کارهای دیگر، مثل نشست‌ها، پیام‌ها و تأییدها. برنامه نشان می‌دهد که راه «رمزنگاری نشده» است.
- **یک ضعف که باید صادقانه بگوییم:** ورودِ خودِ رایانه هم از همین راه می‌رود. در شبکه‌ای که به آن اعتماد ندارید از `https` استفاده کنید.
- **اگر لازم شد کلید وارد کنید:** از نشانی `https` یا تونل استفاده کنید، یا کلید را پای رایانه وارد کنید.
- **چه چیزی عوض شد:** قانون همان قانون قبلی است. فقط پیام برنامه حالا دلیل را به زبان ساده می‌گوید.

### چرا تنظیمات DSH روی گوشی نیست؟

DSH فقط یک راه برای خواندن تنظیمات دارد: **همه را یک‌جا** می‌فرستد. بین آن‌ها ممکن است کلیدهای محرمانهٔ افزونه‌ها هم باشد. اگر گوشی بپرسد، آن کلیدها تا گوشی می‌آیند، حتی اگر صفحه نشانشان ندهد. پنهان کردن در آن لحظه دیر است.

پس تنظیمات پای رایانه می‌ماند. چیزهایی که زیاد عوض می‌کنید همین حالا روی گوشی هست: دسترسی‌ها، مدل‌ها، پیش‌تنظیم‌ها، افزونه‌ها، کلیدها و زمان‌بندی‌ها.

این بخش وقتی دوباره باز می‌شود که DSH بتواند تنظیمات را تک‌تک بفرستد، یا برنامهٔ خودمان روی رایانه (`openhubd`) موارد بی‌خطر را همان‌جا جدا کند. زودترین زمان آن M6 است.

## تصمیم‌های دیگر

| پاسخ شما | معنی آن از حالا |
| --- | --- |
| ۱. بخش‌های کنارگذاشتهٔ OpenBot رایگان می‌مانند | متن ده کار و یک سرفصل با برچسب `priority/when-idle` آماده است. وقتی کار آمادهٔ دیگری نباشد، یکی را برمی‌داریم |
| ۲. طراحی درگاه از حالا | پیش‌نویس پروتکل و یک آزمایش کوچک با Blood انجام شد. پیش از M5 کد محصول نوشته نمی‌شود |
| ۳. سپردن کار از یک عامل به عامل دیگر | **ساخته شد.** در گزینه‌های هر گفتگو: «فرستادن به عامل دیگر». می‌نویسید چه کاری لازم است، انتخاب می‌کنید کدام پاسخ‌ها یا تغییرها همراهش برود، و گفتگوی مقصد یا یک گفتگوی تازه را برمی‌گزینید. همهٔ متن را می‌بینید و یک بار می‌زنید. اگر چیزی شبیه گذرواژه باشد، برنامه شمارهٔ خط را می‌گوید و یک بار دیگر می‌پرسد. بعد هر دو گفتگو به هم پیوند دارند. فرستادن عکس و فایل از این راه هنوز ممکن نیست |
| ۴. پیوند بین رایانه‌ها در M6 | برنامه عوض شد. OpenTunnel هم بررسی شد |
| ۵. هشدارها | اول «متصل بمان» در M3 و بعد سرویس پوش به انتخاب خودتان در M4. بدون گوگل. هیچ اعلانی دکمهٔ اجازه یا رد ندارد |
| ۶. شخصیت‌ها و نمودار وضعیت | **ساخته شد.** نمودار صفحهٔ اصلی یک حلقهٔ نرم با شش بخش است. هر بخش را بزنید جلو می‌آید، و یک دکمهٔ کوچک به آن عمق می‌دهد. هر گفتگو چهرهٔ کوچک خودش را دارد: ۶ بدن و ۴ نوع چشم، سفید تا وقتی خودتان رنگ انتخاب کنید. در «ظاهر» بدن، چشم، رویه، هر رنگی و نام را تعیین می‌کنید. رنگ هیچ‌وقت وضعیت را نشان نمی‌دهد؛ حالت بدن نشان می‌دهد |

**OpenTunnel به زبان ساده.** به رایانهٔ شما یک نشانی وب می‌دهد که گوشی از هر جا به آن می‌رسد، بدون حساب کاربری. شرکت میانی نمی‌تواند به‌سادگی داده‌ها را بخواند. ولی نشانی مال اوست و از نظر فنی می‌تواند خودش را جای رایانهٔ شما جا بزند. برای همین اول قفل خودمان را اضافه می‌کنیم: گوشی هنگام اسکن کد، کلید رایانهٔ شما را یاد می‌گیرد و هیچ‌کس دیگری را نمی‌پذیرد. این سرویس جوان است و در ماه دسامبر چند روز بد داشت. پس یک راه اضافه خواهد بود، نه تنها راه، و تا خودتان روشنش نکنید خاموش است.

**دربارهٔ هشدارها، صادقانه.** «متصل بمان» یک اعلان همیشگی نشان می‌دهد و کمی باتری مصرف می‌کند. گوشی‌های شیائومی چنین برنامه‌هایی را متوقف می‌کنند، مگر این‌که دو تنظیم را خودتان عوض کنید، و برنامه نمی‌تواند آن‌ها را بررسی کند. هیچ‌کس نمی‌تواند قول بدهد که هشدار همیشه می‌رسد.

## پرسش از شما

1. آیا OpenTunnel، بعد از آماده شدن قفل خودمان، به‌عنوان یک راه اضافه در M5 بیاید؟ پیشنهاد ما بله است.
2. آیا می‌توانیم چند شب از گوشی شما برای اندازه‌گیری باتری استفاده کنیم؟ پیش از ساختن «متصل بمان» به آن نیاز داریم.
3. شش بخش از کارهای زمان بیکاری پیش از کدنویسی به نظر شما نیاز دارد: کیف پول، اطلاعات مشتریان، ایمیل، بازارچه، خودرو و سکوهای دیگر. عجله‌ای نیست. پرسش‌ها در `DEFERRED.md` است.

</div>
