interface BrandLogoProps {
  className?: string;
}

export function BrandLogo({ className = 'h-9 w-9' }: BrandLogoProps) {
  return (
    <svg
      viewBox="0 0 64 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-hidden="true"
    >
      <defs>
        <linearGradient id="runscoreBrandGrad" x1="6" y1="6" x2="58" y2="58" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#34d399" />
          <stop offset="100%" stopColor="#059669" />
        </linearGradient>
      </defs>
      <rect x="4" y="4" width="56" height="56" rx="16" fill="url(#runscoreBrandGrad)" />
      {/* Dynamic runner figure + track speed lines */}
      <circle cx="39" cy="17" r="4.5" fill="#041510" />
      <path
        d="M23 28.5L31.5 23.5L39 27.5L46 24"
        stroke="#041510"
        strokeWidth="4.2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M33 25L29 37L38 41.5L35 50"
        stroke="#041510"
        strokeWidth="4.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path d="M29 37L20 46.5" stroke="#041510" strokeWidth="4.4" strokeLinecap="round" />
      <path
        d="M13 34H20M11 40H17"
        stroke="#041510"
        strokeWidth="3"
        strokeLinecap="round"
        opacity="0.65"
      />
    </svg>
  );
}
