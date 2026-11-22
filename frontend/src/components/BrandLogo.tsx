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
      <rect x="4" y="4" width="56" height="56" rx="14" fill="#FC4C02" />
      <circle cx="39" cy="17.5" r="4.5" fill="#FFFFFF" />
      <path
        d="M23 28.5L31.5 23.5L39 27.5L46 24"
        stroke="#FFFFFF"
        strokeWidth="4.2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M33 25L29 37L38 41.5L35 50"
        stroke="#FFFFFF"
        strokeWidth="4.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path d="M29 37L20 46.5" stroke="#FFFFFF" strokeWidth="4.4" strokeLinecap="round" />
      <path
        d="M13 34H20M11 40H17"
        stroke="#FFFFFF"
        strokeWidth="3"
        strokeLinecap="round"
        opacity="0.72"
      />
    </svg>
  );
}
