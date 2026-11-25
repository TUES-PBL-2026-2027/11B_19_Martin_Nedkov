interface BrandLogoProps {
  className?: string;
}

export function BrandLogo({ className = 'h-8 w-8' }: BrandLogoProps) {
  return (
    <svg
      viewBox="0 0 64 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-hidden="true"
    >
      <rect x="3" y="3" width="58" height="58" rx="16" fill="#111827" />
      {/* Outer stadium-track curve forming aerodynamic R */}
      <path
        d="M18 47V25C18 18.373 23.373 13 30 13H37C43.627 13 49 18.373 49 25C49 31.627 43.627 37 37 37H26"
        stroke="#FFFFFF"
        strokeWidth="4.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      {/* Inner parallel running lane */}
      <path
        d="M25.5 47V25C25.5 22.515 27.515 20.5 30 20.5H36.5C38.985 20.5 41 22.515 41 25C41 27.485 38.985 29.5 36.5 29.5H31"
        stroke="#FFFFFF"
        strokeOpacity="0.42"
        strokeWidth="2.8"
        strokeLinecap="round"
      />
      {/* Hub core node + forward stride leg */}
      <circle cx="33.5" cy="25" r="3.4" fill="#FC4C02" />
      <path
        d="M34 36.5L46.5 49"
        stroke="#FC4C02"
        strokeWidth="5"
        strokeLinecap="round"
      />
    </svg>
  );
}
