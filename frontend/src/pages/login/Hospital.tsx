// Perspective facade panels share one vanishing line, including the glass reflections.
function Wing({
  x,
  y,
  w,
  skew,
  rows,
  cols = Math.round(w / 24),
  shade = false,
}: {
  x: number
  y: number
  w: number
  skew: number
  rows: number
  cols?: number
  shade?: boolean
}) {
  const cell = (w - 24) / cols
  return (
    <g transform={'matrix(1 ' + skew + ' 0 1 ' + x + ' ' + y + ')'}>
      <rect width={w} height={rows * 44 + 80} fill={shade ? '#b6d9ef' : 'url(#wall)'} />
      <rect y="6" width={w} height="4" fill="#96c4e2" />
      {Array.from({ length: rows }, (_, i) => (
        <g key={i} transform={'translate(12 ' + (22 + i * 44) + ')'}>
          <rect width={w - 24} height="28" fill={shade ? '#4195c9' : 'url(#glass)'} />
          {Array.from({ length: cols }, (_, j) => (
            <g key={j}>
              <rect
                x={cell * j}
                width={cell - 2}
                height="28"
                fill="#fff"
                opacity={((j * 17 + i * 13) % 7) * 0.045}
              />
              <path d={'M' + cell * j + ' 0v28'} stroke="#dbf6ff" strokeWidth="2" />
            </g>
          ))}
          <path d={'M0 1h' + (w - 24)} stroke="#1a6da5" opacity=".48" strokeWidth="3" />
          <rect y="29" width={w - 24} height="3" fill="#91bfdf" opacity=".5" />
        </g>
      ))}
    </g>
  )
}
export default function Hospital() {
  return (
    <svg className="hospital" aria-hidden viewBox="0 0 760 520" fill="none">
      <defs>
        <linearGradient id="glass" x2="0.4" y2="1">
          <stop stopColor="#2889c5" />
          <stop offset="1" stopColor="#95daf8" />
        </linearGradient>
        <linearGradient id="wall">
          <stop stopColor="#dcf1ff" />
          <stop offset="1" stopColor="white" />
        </linearGradient>
        <linearGradient id="leaf" x2="0.9" y2="1">
          <stop stopColor="#9ae3c6" />
          <stop offset="1" stopColor="#299cab" />
        </linearGradient>
        <g id="tree">
          <path
            d="M-31 -16Q-45 -41 -30 -62C-33 -121 18 -125 23 -75C58 -29 23 4 -12 -7Z"
            fill="url(#leaf)"
          />
          <path d="M0 28V-78m0 44l-20 -21m20 34l21 -32" stroke="#347a94" strokeWidth="3" />
        </g>
      </defs>
      <path
        d="M0 140h188q-6-23-38-20c-5-51-94-46-98-3q-44-9-52 23M537 100h260q-21-35-57-24c-4-72-118-69-131-9q-54-6-72 33"
        fill="white"
        opacity=".7"
      />
      <path
        d="M170 55q13-3 20 7q5-13 17-14m8 32q8-2 13 4q4-8 12-10M554 158q10-4 16 5q4-9 14-11"
        stroke="#559dc4"
        strokeWidth="3"
        strokeLinecap="round"
      />
      <path d="M0 227h59v52h31v-94h53v140h453v-86h48v41h47V172h43v114h26v196H0" fill="#b5ddf5" />
      <Wing x={230} y={80} w={220} skew={-0.21} rows={9} />
      <Wing x={450} y={34} w={115} skew={0.32} rows={9} shade />
      <Wing x={-12} y={283} w={290} skew={-0.19} rows={5} />
      <Wing x={278} y={228} w={86} skew={0.33} rows={5} shade />
      <Wing x={503} y={226} w={300} skew={0.19} rows={6} shade />
      <path d="M328 461V175l130-23v311" fill="white" />
      <path d="M458 152l45 15v285h-45" fill="#b6d9ef" />
      <g transform="matrix(1 -.16 0 1 328 175)">
        <path d="M53 22h24v22h22v24H77v22H53V68H31V44h22Z" fill="#0284c7" />
        <rect x="15" y="113" width="100" height="190" fill="url(#glass)" />
        {[35, 55, 75, 95].map((x) => (
          <path key={x} d={'M' + x + ' 113v190'} stroke="white" strokeWidth="4" />
        ))}
      </g>
      <path d="M0 453h760v67H0" fill="#cbebfa" />
      <path d="M0 451h760v10H0" fill="#94c6e0" />
      <path d="M322 450h139l158 70H152" fill="#eaf8ff" />
      <path d="M268 373h250v78H268z" fill="#216698" />
      <path d="M308 385h170v66H308z" fill="url(#glass)" stroke="#d5f3ff" strokeWidth="5" />
      <path d="M350 385v66m43-66v66m43-66v66" stroke="white" strokeWidth="3" />
      <path d="M256 374v-27h274v27" fill="#fff" />
      <path d="M256 370h274v8H256" fill="#0284c7" />
      <path d="M279 379v74m228-74v74" stroke="#e8f5ff" strokeWidth="12" />
      <path
        d="M0 452v-31q28-32 52 1q23-28 53 2q19-15 39 3q70-41 95 25M550 452q20-32 55-21q33-36 64-10q26-37 52 0q24-29 39-19v50"
        fill="#53babb"
      />
      {[
        [30, 430, 1.35],
        [110, 442, 0.93],
        [223, 425, 0.7],
        [575, 430, 0.72],
        [649, 418, 1.2],
        [736, 431, 1.6],
      ].map(([x, y, z]) => (
        <use key={x} href="#tree" transform={'translate(' + x + ' ' + y + ') scale(' + z + ')'} />
      ))}
      <path d="M0 478h208l-34 9H0m760-10H563l35 9h162" fill="#aad6ea" />
    </svg>
  )
}
