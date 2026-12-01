import { FileText } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { usePageMeta } from '../utils/seo';

const PRIVACY_EMAIL = import.meta.env.VITE_PRIVACY_EMAIL || 'runhub.bg.privacy@gmail.com';
const CONTROLLER_NAME = import.meta.env.VITE_CONTROLLER_NAME || 'RunHub България';

export function TermsPage() {
  const [lang, setLang] = useState<'bg' | 'en'>('bg');

  usePageMeta({
    title: 'Общи условия (Terms of Service) | RunHub Bulgaria',
    description:
      'Общи условия за ползване на платформата RunHub България — правила за акаунти, потвърждаване на профили, източници на състезателни резултати и отговорност.',
    canonicalPath: '/terms',
  });

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-col gap-4 rounded-2xl border border-neutral-200 bg-white p-6 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-3">
          <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-orange-50 text-[#FC4C02]">
            <FileText className="h-5 w-5" />
          </div>
          <div>
            <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-2xl">
              {lang === 'bg' ? 'Общи условия за ползване' : 'Terms of Service'}
            </h1>
            <p className="mt-1 text-xs text-neutral-500">
              {lang === 'bg'
                ? `Правила за използване на ${CONTROLLER_NAME}`
                : `Terms governing the use of ${CONTROLLER_NAME}`}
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
            <h2 className="text-base font-extrabold text-neutral-900">1. Обхват и предмет</h2>
            <p>
              Настоящите Общи условия уреждат отношенията между оператора на платформата{' '}
              <strong>{CONTROLLER_NAME}</strong> (<code>runscore-bg.vercel.app</code>) и
              посетителите и регистрираните потребители. С достъпа и използването на сайта Вие се
              съгласявате с тези условия и с нашата{' '}
              <Link to="/privacy" className="font-semibold text-[#FC4C02] hover:underline">
                Политика за поверителност
              </Link>
              .
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              2. Потребителски акаунти и сигурност
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                За разглеждане на състезания и резултати не се изисква регистрация. При
                доброволно създаване на акаунт се задължавате да предоставите валиден имейл адрес и
                да пазите данните си за достъп.
              </li>
              <li>
                Потребителите носят отговорност за съдържанието (биография, ръчно въведени рекорди,
                външни линкове), което публикуват в потвърдения си профил.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              3. Потвърждаване на профил (Profile Claiming) и Strava / GPX
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                Забранено е заявяването или представянето за друг реален състезател. При
                злоупотреба или фалшиво заявяване профилът се отнема и акаунтът може да бъде
                ограничен.
              </li>
              <li>
                Верификацията чрез <code>.gpx</code> файл, стартов номер или Strava се използва
                единствено за потвърждаване на самоличността и синхронизиране на лични постижения.
              </li>
              <li>
                Ако в профила Ви погрешно е обединен резултат на друг човек със същото име, можете
                да го отделите чрез бутона <em>„Not my result“</em>.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              4. Източници на резултати и точност на данните
            </h2>
            <p>
              Състезателните календари, класиранията и времената в платформата се агрегират от
              публични официални протоколи и партньорски платформи за времеизмерване с посочване на
              източника. Платформата се предоставя „както е“ (<em>as is</em>) с информационна цел и
              не замества официалните протоколи на съответните организатори или БФЛА. При
              несъответствие меродавен е официалният протокол на организатора.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              5. Допустима употреба и забрана за злоупотреби
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                Забранява се автоматизираното масово извличане (scraping), претоварване на API
                интерфейсите или опитите за заобикаляне на защитите на платформата.
              </li>
              <li>
                Забранява се използването на данни от платформата за спам, директен маркетинг или
                незаконосъобразно профилиране на участници.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              6. Интелектуална собственост и сигнали от организатори
            </h2>
            <p>
              Програмният код, дизайнът, структурата и визуалните карти на платформата са обект на
              закрила. Правата върху оригиналните състезателни протоколи принадлежат на съответните
              им организатори и тайминг компании. Организатор, който желае корекция, актуализация
              или премахване на свое събитие или източник, може да пише на{' '}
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
              7. Ограничаване на отговорността и приложимо право
            </h2>
            <p>
              Операторът не носи отговорност за временна недостъпност на услугата, неточности в
              първичните протоколи на трети страни или косвени вреди. За всички неуредени въпроси се
              прилага действащото законодателство на <strong>Република България</strong> и правото
              на Европейския съюз.
            </p>
          </section>
        </div>
      ) : (
        <div className="space-y-5 rounded-2xl border border-neutral-200 bg-white p-6 text-sm leading-relaxed text-neutral-700 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">1. Scope &amp; Acceptance</h2>
            <p>
              These Terms of Service govern your access to and use of{' '}
              <strong>{CONTROLLER_NAME}</strong> (<code>runscore-bg.vercel.app</code>). By using the
              platform, you agree to these Terms and our{' '}
              <Link to="/privacy" className="font-semibold text-[#FC4C02] hover:underline">
                Privacy Policy
              </Link>
              .
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              2. Accounts &amp; User Content
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                Browsing races and public results does not require an account. If you register, you
                must provide a valid email address and safeguard your credentials.
              </li>
              <li>
                You are responsible for any bio, custom personal records, or links you add to your
                claimed profile.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              3. Profile Claiming &amp; Verification
            </h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                Impersonating another athlete or claiming a profile that does not belong to you is
                strictly prohibited and will result in revocation and account suspension.
              </li>
              <li>
                Uploaded <code>.gpx</code> tracks, bib numbers, and Strava connections are used
                exclusively to verify identity and sync personal bests.
              </li>
              <li>
                If a namesake&apos;s race result was merged into your profile, you may unlink it via{' '}
                <em>&ldquo;Not my result&rdquo;</em>.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              4. Race Data &amp; Disclaimer
            </h2>
            <p>
              Race calendars, finish times, and rankings are compiled from public official race
              protocols and partner timing feeds with attribution. Data is provided{' '}
              <em>&ldquo;as is&rdquo;</em> for informational purposes; official organizer or BFLA
              records always govern in case of discrepancy.
            </p>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">5. Acceptable Use</h2>
            <ul className="list-disc space-y-1.5 pl-5">
              <li>
                Automated bulk scraping, abusive API traffic, or bypassing technical safeguards is
                prohibited.
              </li>
              <li>
                Using athlete information from this site for spam, unsolicited marketing, or
                unlawful profiling is prohibited.
              </li>
            </ul>
          </section>

          <section className="space-y-2">
            <h2 className="text-base font-extrabold text-neutral-900">
              6. Intellectual Property &amp; Organizer Requests
            </h2>
            <p>
              Platform software, UI design, and generated cards are protected. Original race
              protocols remain the property of their respective organizers and timing providers.
              Organizers requesting updates or source removal may contact{' '}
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
              7. Limitation of Liability &amp; Governing Law
            </h2>
            <p>
              To the extent permitted by law, the operator is not liable for temporary downtime,
              upstream timing inaccuracies, or indirect damages. These Terms are governed by the
              laws of the <strong>Republic of Bulgaria</strong> and applicable EU law.
            </p>
          </section>
        </div>
      )}
    </div>
  );
}
