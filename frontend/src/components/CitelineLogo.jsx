/**
 * Custom geometric SVG mark for Citeline: a stylized document frame with an inline citation highlight bar.
 */
export default function CitelineLogo({ className = 'w-8 h-8' }) {
  return (
    <div
      className={`${className} rounded-lg bg-zinc-900 border border-zinc-800 flex items-center justify-center shrink-0`}
    >
      <svg
        viewBox="0 0 24 24"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        className="w-4.5 h-4.5 w-[18px] h-[18px]"
        aria-hidden="true"
      >
        <path
          d="M6.5 3.75H13.75L18.25 8.25V19.25C18.25 19.9404 17.6904 20.5 17 20.5H6.5C5.80964 20.5 5.25 19.9404 5.25 19.25V5C5.25 4.30964 5.80964 3.75 6.5 3.75Z"
          stroke="#A1A1AA"
          strokeWidth="1.6"
          strokeLinejoin="round"
        />
        <path
          d="M13.5 3.75V8.5H18.25"
          stroke="#A1A1AA"
          strokeWidth="1.6"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
        <rect x="8" y="11.5" width="7.5" height="2.2" rx="1.1" fill="#14B8A6" />
        <path
          d="M8 16.25H13.5"
          stroke="#E4E4E7"
          strokeWidth="1.6"
          strokeLinecap="round"
        />
      </svg>
    </div>
  );
}
