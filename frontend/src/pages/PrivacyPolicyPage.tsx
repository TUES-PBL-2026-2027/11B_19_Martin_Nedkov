import { ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { usePageMeta } from '../utils/seo';

const PRIVACY_EMAIL = import.meta.env.VITE_PRIVACY_EMAIL || 'runhub.bg.privacy@gmail.com';
const CONTROLLER_NAME = import.meta.env.VITE_CONTROLLER_NAME || 'RunHub България';
const CONTROLLER_EIK = import.meta.env.VITE_CONTROLLER_EIK || '';
const CONTROLLER_ADDRESS = import.meta.env.VITE_CONTROLLER_ADDRESS || '';
const IS_COMMERCIAL = import.meta.env.VITE_COMMERCIAL_MODE === 'true';

export function PrivacyPolicyPage() {
  const [lang, setLang] = useState<'bg' | 'en'>('bg');

  usePageMeta({
    title: 'Политика за поверителност и GDPR | RunHub Bulgaria',
    description:
      'Информация по чл. 13 и чл. 14 от GDPR/ОРЗД за обработването на лични данни, източниците на спортни резултати и правата на бегачите в RunHub България.',
    canonicalPath: '/privacy',
  });

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-col gap-4 rounded-2xl border border-neutral-200 bg-white p-6 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-orange-50 text-[#FC4C02]">
            <ShieldCheck className="h-5 w-5" />
          </div>
          <div>
            <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-2xl">
              {lang === 'bg' ? 'Политика за поверителност (GDPR)' : 'Privacy Policy & GDPR Notice'}
            </h1>
            <p className="mt-1 text-xs text-neutral-500">
              {lang === 'bg'
                ? 'Уведомление по чл. 13 и чл. 14 от Регламент (ЕС) 2016/679 (ОРЗД) и ЗЗЛД'
                : 'Disclosure under Art. 13 & Art. 14 of Regulation (EU) 2016/679 (GDPR)'}
            </p>
          </div>
        </div>

        <div className="inline-flex shrink-0 self-start rounded-xl bg-neutral-100 p-1">
          {(['bg', 'en'] as const).map((l) => (
            <button
              key={l}
              type="button"
              onClick={() => setLang(l)}
              className={`rounded-lg px-3 py-1.5 text-xs font-bold uppercase transition ${
                lang === l
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-500 hover:text-neutral-900'
              }`}
            >
              {l}
            </button>
          ))}
        </div>
      </div>

      {lang === 'bg' ? (
        <div className="space-y-5 rounded-2xl border border-neutral-200 bg-white p-6 text-sm leading-relaxed text-neutral-700 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              1. Администратор на лични данни и контакт
            </h2>
            <p>
              {IS_COMMERCIAL ? (
                <>
                  Платформата <strong>{CONTROLLER_NAME}</strong> (достъпна на{' '}
                  <code>runscore-bg.vercel.app</code>)
                  {CONTROLLER_EIK ? `, ЕИК ${CONTROLLER_EIK}` : ''}
                  {CONTROLLER_ADDRESS ? `, със седалище ${CONTROLLER_ADDRESS}` : ''}, обработва
                  лични данни в качеството си на администратор по смисъла на чл. 4, т. 7 от Общия
                  регламент относно защитата на данните (GDPR) и Закона за защита на личните данни
                  (ЗЗЛД).
                </>
              ) : (
                <>
                  Платформата <strong>{CONTROLLER_NAME}</strong> (достъпна на{' '}
                  <code>runscore-bg.vercel.app</code>) е независим{' '}
                  <strong>некомерсиален, образователен и общностен проект</strong>. Проектът не
                  показва реклами, не продава лични данни и не се монетизира комерсиално, като
                  обработва лични данни в качеството си на администратор по смисъла на чл. 4, т. 7
                  от Общия регламент относно защитата на данните (GDPR) и Закона за защита на
                  личните данни (ЗЗЛД).
                </>
              )}
            </p>
            <p>
              Контакт по въпроси за поверителност и упражняване на права по GDPR:{' '}
              <a
                href={`mailto:${PRIVACY_EMAIL}`}
                className="font-semibold text-[#FC4C02] hover:underline"
              >
                {PRIVACY_EMAIL}
              </a>
              .
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              2. Какви лични данни обработваме и откъде идват (чл. 13 и чл. 14 GDPR)
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Публични състезателни резултати (данни, получени непряко по чл. 14):</strong>{' '}
                име и фамилия на участника, пол, клуб, град (ако е наличен), стартов номер, дистанция,
                постигнато време и класиране. Източници на публичните протоколи са официални
                български платформи за времеизмерване и организатори: <strong>5kmrun.bg</strong>,{' '}
                <strong>XLkmrun</strong>, <strong>Tracksport.Live</strong>,{' '}
                <strong>RunBG Trail Series</strong>, <strong>my.raceresult.com</strong>,{' '}
                <strong>Sporthive</strong> и архиви на <strong>БФЛА</strong>.
              </li>
              <li>
                <strong>Потребителски акаунти (данни, предоставени директно по чл. 13):</strong>{' '}
                имейл адрес, показвано име и криптирана парола (хеш), когато доброволно създадете
                профил в RunHub.
              </li>
              <li>
                <strong>Strava и GPX верификация (по избор):</strong> при изрично свързване на Strava
                акаунт или качване на <code>.gpx</code> файл за потвърждаване на профил,
                обработваме съответния Strava ID / OAuth токен и GPS следа единствено за потвърждаване
                на идентичността и синхронизиране на лични рекорди.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              3. Цели и правно основание (чл. 6 GDPR)
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Легитимен интерес (чл. 6, пар. 1, б. „е“ GDPR):</strong>{' '}
                {IS_COMMERCIAL
                  ? 'поддържане на единен спортен архив, класирания, статистика и информиране на бегаческата общност в България въз основа на публично оповестени официални протоколи и партньорски данни (без продажба на лични данни).'
                  : 'поддържане на некомерсиален спортен архив за образователни цели и информиране на бегаческата общност в България (статистики, ранглисти и обединени резултати без реклами или продажба на данни) въз основа на вече публично оповестени официални спортни протоколи.'}
              </li>
              <li>
                <strong>Изпълнение на договор / услуга (чл. 6, пар. 1, б. „б“ GDPR):</strong>{' '}
                управление на регистрирания Ви акаунт, потвърден профил на бегач и настройки за
                поверителност.
              </li>
              <li>
                <strong>Съгласие (чл. 6, пар. 1, б. „а“ GDPR):</strong> свързване със Strava,
                добавяне на собствени рекорди и биография. Можете да оттеглите съгласието си по
                всяко време.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              4. Технически мерки за защита и минимизиране на данните
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Без индексиране в търсачките на непотвърдени профили:</strong> профили на
                бегачи, които не са потвърдени (claimed) от самия участник, са изключени от{' '}
                <code>sitemap.xml</code> и имат директивен таг <code>noindex, nofollow</code>, за да
                не се появяват в Google/Bing.
              </li>
              <li>
                <strong>Защита на непълнолетни и деца:</strong> детски бягания, младежки категории
                (напр. U18, U16, Детско бягане) и участници под 18-годишна възраст се филтрират
                автоматично при импортиране и не се публикуват.
              </li>
              <li>
                <strong>Минимизиране на данните:</strong> точната година на раждане не се показва
                публично в профилите, директорията или националните ранглисти (видима е единствено
                за самия собственик след вход).
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              5. Срок на съхранение и Ваши права (чл. 15–22 GDPR)
            </h2>
            <p>
              Данните се съхраняват за периода на поддържане на спортния архив или до постъпване на
              основателно възражение / искане за изтриване. Имате право на достъп, корекция,
              изтриване („право да бъдеш забравен“), ограничаване, преносимост и{' '}
              <strong>право на възражение (чл. 21 GDPR)</strong>.
            </p>
            <p>
              <strong>Бързо скриване без акаунт:</strong> на страницата на всеки непотвърден профил в{' '}
              <Link to="/runners" className="font-semibold text-[#FC4C02] hover:underline">
                директорията на бегачите
              </Link>{' '}
              има бутон <em>„Request removal (GDPR)“</em>, чрез който можете да подадете заявка за
              скриване на данните Ви без да се регистрирате. Собствениците на потвърден профил
              могат да го скрият мигновено от бутона <em>„Hide profile (GDPR)“</em>.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              6. Бисквитки (Cookies) и локално съхранение
            </h2>
            <p>
              Използваме <code>localStorage</code> в браузъра единствено за поддържане на Вашата
              сесия (JWT токен при вход), кеширане на страници за по-бързо зареждане и запомняне на
              избора Ви за поверителност. Незадължителни бисквитки за анализ или реклама се
              активират единствено при изрично съгласие чрез банера за бисквитки.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              7. Право на жалба до надзорен орган (КЗЛД)
            </h2>
            <p>
              Ако смятате, че правата Ви по GDPR са нарушени, имате право да подадете жалба до{' '}
              <strong>Комисията за защита на личните данни (КЗЛД)</strong>: гр. София 1592, бул.
              „Проф. Цветан Лазаров“ № 2, уебсайт:{' '}
              <a
                href="https://www.cpdp.bg"
                target="_blank"
                rel="noreferrer"
                className="font-semibold text-[#FC4C02] hover:underline"
              >
                www.cpdp.bg
              </a>
              .
            </p>
          </section>
        </div>
      ) : (
        <div className="space-y-5 rounded-2xl border border-neutral-200 bg-white p-6 text-sm leading-relaxed text-neutral-700 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              1. Data Controller &amp; Contact
            </h2>
            <p>
              {IS_COMMERCIAL ? (
                <>
                  <strong>{CONTROLLER_NAME}</strong> (<code>runscore-bg.vercel.app</code>)
                  {CONTROLLER_EIK ? `, Reg. No. ${CONTROLLER_EIK}` : ''}
                  {CONTROLLER_ADDRESS ? `, ${CONTROLLER_ADDRESS}` : ''}, acts as a Data Controller
                  under Art. 4(7) of the EU General Data Protection Regulation (GDPR) and the
                  Bulgarian Personal Data Protection Act (ЗЗЛД).
                </>
              ) : (
                <>
                  <strong>{CONTROLLER_NAME}</strong> (<code>runscore-bg.vercel.app</code>) is an
                  independent <strong>non-commercial educational and community project</strong> with
                  no advertising, no data monetization, and no sale of personal data. It acts as a
                  Data Controller under Art. 4(7) of the EU General Data Protection Regulation
                  (GDPR) and the Bulgarian Personal Data Protection Act (ЗЗЛД).
                </>
              )}
            </p>
            <p>
              Privacy &amp; GDPR contact:{' '}
              <a
                href={`mailto:${PRIVACY_EMAIL}`}
                className="font-semibold text-[#FC4C02] hover:underline"
              >
                {PRIVACY_EMAIL}
              </a>
              .
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              2. Personal Data Processed &amp; Sources (Art. 13 &amp; Art. 14 GDPR)
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Public race results (Art. 14 indirect collection):</strong> participant name,
                gender, club, city (if listed), bib number, distance, finish time, and rank compiled
                from official public Bulgarian timing platforms and organizers:{' '}
                <strong>5kmrun.bg</strong>, <strong>XLkmrun</strong>,{' '}
                <strong>Tracksport.Live</strong>, <strong>RunBG Trail Series</strong>,{' '}
                <strong>my.raceresult.com</strong>, <strong>Sporthive</strong>, and{' '}
                <strong>BFLA</strong> archives.
              </li>
              <li>
                <strong>User accounts (Art. 13 direct collection):</strong> email address, display
                name, and hashed password when you voluntarily register an account.
              </li>
              <li>
                <strong>Optional Strava &amp; GPX verification:</strong> when you explicitly connect
                Strava or upload a <code>.gpx</code> file to verify ownership, we process your Strava
                ID / OAuth tokens and GPS track solely for identity verification and syncing
                personal records.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              3. Legal Bases (Art. 6 GDPR)
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Legitimate Interest (Art. 6(1)(f)):</strong>{' '}
                {IS_COMMERCIAL
                  ? 'maintaining a unified Bulgarian running archive, race results lookup, and community rankings from public official race protocols and partner timing feeds (without selling personal data).'
                  : 'maintaining a non-commercial Bulgarian running archive, race results lookup, and community rankings for educational and sports-community purposes (with zero ads or data sales) from already-public official race protocols.'}
              </li>
              <li>
                <strong>Contract (Art. 6(1)(b)):</strong> operating your registered RunHub account and
                claimed athlete profile.
              </li>
              <li>
                <strong>Consent (Art. 6(1)(a)):</strong> optional Strava integration, custom PRs, and
                profile bio (revocable at any time).
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              4. Safeguards &amp; Data Minimization
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                <strong>Search engine exclusion:</strong> unclaimed runner profiles are excluded
                from <code>sitemap.xml</code> and emit <code>noindex, nofollow</code> meta tags so
                unverified individuals are not indexed by Google or Bing.
              </li>
              <li>
                <strong>Protection of minors:</strong> kids&apos; runs, youth categories (U18, U16,
                Kids, etc.), and runners under 18 are filtered out during ingestion.
              </li>
              <li>
                <strong>Data minimization:</strong> exact birth years are never exposed on public
                runner profiles, the runner directory, or national rankings (only visible to the
                authenticated profile owner).
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              5. Your Rights &amp; No-Account Opt-Out (Art. 15–22 GDPR)
            </h2>
            <p>
              You have the right of access, rectification, erasure, restriction, portability, and
              the <strong>right to object (Art. 21 GDPR)</strong>. Every public profile in the{' '}
              <Link to="/runners" className="font-semibold text-[#FC4C02] hover:underline">
                Runners Directory
              </Link>{' '}
              includes a <em>&ldquo;Request removal (GDPR)&rdquo;</em> button that works{' '}
              <strong>without creating an account</strong>. Claimed profile owners can also hide
              their profile immediately via <em>&ldquo;Hide profile (GDPR)&rdquo;</em>.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              6. Cookies &amp; Browser Storage
            </h2>
            <p>
              We use browser <code>localStorage</code> strictly for essential session authentication
              (JWT token), performance caching, and storing your consent preference. Any optional
              analytics or advertising cookies are only loaded if you explicitly opt in via the
              cookie banner.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              7. Supervisory Authority
            </h2>
            <p>
              You have the right to lodge a complaint with the Bulgarian Commission for Personal Data
              Protection (CPDP / КЗЛД): 2 Prof. Tsvetan Lazarov Blvd., 1592 Sofia, Bulgaria —{' '}
              <a
                href="https://www.cpdp.bg"
                target="_blank"
                rel="noreferrer"
                className="font-semibold text-[#FC4C02] hover:underline"
              >
                www.cpdp.bg
              </a>
              .
            </p>
          </section>
        </div>
      )}
    </div>
  );
}
