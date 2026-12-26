import icons from './icons.json';
import { type CSSProperties, type ReactNode, useEffect, useState } from 'react';
import { AbsoluteFill, Audio, continueRender, delayRender, getInputProps, Img, random, useCurrentFrame } from 'remotion';
import { brand, color, file, fit, fontsReady, mono, setAccent, stack, tile, widthOf } from './brand';
import { progress, travel } from './motion';
import { CARDS_DARK, cuts, type SceneId, total } from './timeline';

// The logo never leaves the middle of the frame while everything else cuts around it, in the brand colour, black and white only.
/** Render with --props to set tall: 1080x1920 for Reels, Shorts and TikTok. */
export const tall = Boolean(getInputProps().tall);
export const [W, H] = tall ? [1080, 1920] : [1920, 1080];
const [CX, CY] = [W / 2, H / 2];
const { ratio } = brand.logo;
const MARK_H = (ratio >= 1 ? 160 / Math.min(ratio, 2) : 184) * (tall ? 1.25 : 1);
const HALF = (MARK_H * ratio) / 2;
const LEFT = CX - HALF; // words and lists line up with the logo's left edge
const dawn = () => `linear-gradient(${color.darkest}, ${color.dark} 30%, ${color.accent} 54%, ${color.bright} 70%, ${color.soft} 86%, ${color.pale})`;

type Ground = 'light' | 'dark' | 'accent';
/** The logo, coloured for what is behind it: a flat one turns black or white, a detailed one gets a white edge, a badge stays as it is. */
const Mark = ({ size = MARK_H, on = 'light', style }: { size?: number; on?: Ground; style?: CSSProperties }) => {
  const white = on === 'dark' || (on === 'accent' && color.onIsWhite);
  const e = Math.max(2, size / 46);
  const edge = [[e, 0], [-e, 0], [0, e], [0, -e]].map(([x, y]) => `drop-shadow(${x}px ${y}px 0 #fff)`).join(' ');
  const flat = white ? 'brightness(0) invert(1)' : on === 'accent' || brand.logo.light ? 'brightness(0)' : undefined;
  const filter = brand.logo.kind === 'flat' ? flat : brand.logo.kind === 'detailed' && on !== 'light' ? edge : undefined;
  return <Img src={file('logo.png')} style={{ height: size, width: size * ratio, maxWidth: 'none', display: 'block', borderRadius: brand.logo.kind === 'badge' ? size * 0.23 : undefined, filter, ...style }} />;
};
const At = ({ x = CX, y = CY, children, style }: { x?: number; y?: number; children?: ReactNode; style?: CSSProperties }) => (
  <div style={{ position: 'absolute', left: x, top: y, transform: 'translate(-50%, -50%)', ...style }}>{children}</div>
);
const Fill = ({ bg, children }: { bg: string; children?: ReactNode }) => <AbsoluteFill style={{ background: bg, overflow: 'hidden' }}>{children}</AbsoluteFill>;
const type = (size: number, ink = color.white): CSSProperties => ({ fontFamily: stack(brand.fonts.display), fontWeight: brand.fonts.weight, fontSize: size, lineHeight: 1, letterSpacing: '-0.03em', whiteSpace: 'nowrap', color: ink });
const text = (size: number, ink: string, weight = 500): CSSProperties => ({ fontFamily: stack(brand.fonts.body), fontWeight: weight, fontSize: size, lineHeight: 1, letterSpacing: '-0.015em', whiteSpace: 'nowrap', color: ink });
const middle: CSSProperties = { position: 'absolute', transform: 'translateY(-50%)' };
/** The logo with a word beside it. */
const Lockup = ({ bg, children, ink = color.white }: { bg: string; children: string; ink?: string }) => (
  <Fill bg={bg}>{tall ? <At y={CY + 215} style={type(fit(children, 168, 960), ink)}>{children}</At> : <div style={{ ...type(fit(children, 96, 1900 - CX - HALF - 60), ink), ...middle, left: CX + HALF + 30, top: CY }}>{children}</div>}</Fill>
);

/** An icon from Shelly's own set. */
const Icon = ({ name, size, ink }: { name: string; size: number; ink: string }) => <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke={ink} color={ink} strokeWidth={1.85} strokeLinecap="round" strokeLinejoin="round" dangerouslySetInnerHTML={{ __html: (icons as Record<string, string>)[name] }} />;
/** One of the brand's icons on a tile: an icon by name, or a picture file as it is. */
const Tile = ({ icon, size, bg = color.accent, ink = color.on, style }: { icon: string; size: number; bg?: string; ink?: string; style?: CSSProperties }) => {
  if (icon.includes('.')) return <Img src={file(icon)} style={{ width: size, height: size, objectFit: 'contain', display: 'block', filter: 'drop-shadow(0 8px 14px #0003)', ...style, background: undefined, boxShadow: undefined }} />;
  return <div style={{ width: size, height: size, borderRadius: size * 0.23, background: bg, display: 'grid', placeItems: 'center', boxShadow: `inset 0 ${size / 90}px 0 #ffffff40`, ...style }}><Icon name={icon} size={size * 0.6} ink={ink} /></div>;
};
const TILE_LOGO = 242;
const LogoTile = () => brand.logo.kind === 'badge'
  ? <Mark size={TILE_LOGO} />
  : <div style={{ width: TILE_LOGO, height: TILE_LOGO, borderRadius: 56, background: `linear-gradient(#fff, ${color.pale})`, display: 'grid', placeItems: 'center', boxShadow: '0 0 0 2px #0000000f, 0 14px 34px #0003' }}><Mark size={Math.min(TILE_LOGO * 0.74, (TILE_LOGO * 0.74) / ratio)} /></div>;

type P = { f: number; g: number; len: number }; // f: frames into the scene, g: frames into the film

const Build = () => tall ? (
  <Fill bg={color.canvas}>
    {[-124, 124].map((d) => <div key={d} style={{ position: 'absolute', left: CX + d, top: 420, width: 2, height: 1080, background: color.line }} />)}
    {[-124, 124].map((d) => <div key={d} style={{ position: 'absolute', top: CY + d, left: 70, width: 940, height: 2, background: color.line }} />)}
    <At><LogoTile /></At>
    <At y={CY - 250} style={type(130, color.ink)}>{brand.name}</At>
    <At y={CY + 230} style={{ display: 'flex', gap: 50 }}>{brand.intro.map((w, i) => <span key={w} style={text(50, i ? color.faint : color.ink, i ? 500 : 600)}>{w}</span>)}</At>
  </Fill>
) : (
  <Fill bg={color.canvas}>
    {[-124, 124].map((d) => <div key={d} style={{ position: 'absolute', left: CX + d, top: 170, width: 2, height: 740, background: color.line }} />)}
    {[-124, 124].map((d) => <div key={d} style={{ position: 'absolute', top: CY + d, left: 320, width: 1280, height: 2, background: color.line }} />)}
    <At><LogoTile /></At>
    <div style={{ ...type(fit(brand.name, 66, 440), color.ink), ...middle, right: 1920 - CX + 180, top: CY }}>{brand.name}</div>
    <div style={{ ...middle, left: CX + 184, top: CY, display: 'grid', gap: 13 }}>{brand.intro.map((w, i) => <span key={w} style={text(31, i ? color.faint : color.ink, i ? 500 : 600)}>{w}</span>)}</div>
  </Fill>
);
const Field = () => tall ? (
  <Fill bg={color.canvas}>
    <At y={CY + 260} style={{ width: 960, height: 190, borderRadius: 95, background: '#fff', boxShadow: '0 0 0 2px #0000000f, 0 14px 40px #0000000d' }}>
      <div style={{ ...text(fit(brand.prompt, 58, 700, brand.fonts.body, 500), color.muted), ...middle, left: 60, top: 95 }}>{brand.prompt}</div>
      <div style={{ position: 'absolute', right: 22, top: 22, width: 146, height: 146, borderRadius: 73, background: color.accent, display: 'grid', placeItems: 'center' }}><Icon name="ArrowUpward" size={80} ink={color.on} /></div>
    </At>
  </Fill>
) : (
  <Fill bg={color.canvas}>
    <div style={{ position: 'absolute', left: LEFT - 74, top: CY - 118, width: 1000, height: 236, borderRadius: 118, background: '#fff', boxShadow: '0 0 0 2px #0000000f, 0 14px 40px #0000000d' }} />
    <div style={{ ...text(fit(brand.prompt, 54, 620 - HALF * 2 + 20, brand.fonts.body, 500), color.muted), ...middle, left: CX + HALF + 40, top: CY }}>{brand.prompt}</div>
    <div style={{ position: 'absolute', left: LEFT + 718, top: CY - 90, width: 180, height: 180, borderRadius: 90, background: color.accent, display: 'grid', placeItems: 'center' }}><Icon name="ArrowUpward" size={96} ink={color.on} /></div>
  </Fill>
);
const Chip = ({ children, on }: { children: string; on?: boolean }) => <div style={{ ...text(42, on ? color.on : color.ink, 600), height: 112, padding: '0 40px', borderRadius: 28, background: on ? color.accent : '#eaeaec', lineHeight: '112px' }}>{children}</div>;
const Chips = () => tall ? (
  <Fill bg={color.canvas}>
    <At y={CY - 230} style={type(150, color.ink)}>{brand.name}</At>
    <At y={CY + 240} style={{ display: 'flex', gap: 30, transform: 'translate(-50%, -50%) scale(1.35)' }}>{brand.chips.map((c, i) => <Chip key={c} on={i === 1}>{c}</Chip>)}</At>
  </Fill>
) : (
  <Fill bg={color.canvas}>
    <div style={{ ...middle, right: 1920 - LEFT + 50, top: CY, display: 'flex', gap: 24 }}><Chip>{brand.chips[0]}</Chip><Chip on>{brand.chips[1]}</Chip></div>
    <div style={{ ...middle, left: CX + HALF + 26, top: CY, display: 'flex', alignItems: 'center', gap: 36 }}><span style={type(fit(brand.name, 84, 460), color.ink)}>{brand.name}</span><Chip>{brand.chips[2]}</Chip></div>
  </Fill>
);
const Keys = () => {
  if (tall) return (
      <Fill bg={dawn()}>
        <div style={{ position: 'absolute', left: CX - 155, bottom: H - CY - 155, width: 310, padding: 24, boxSizing: 'border-box', borderRadius: 64, display: 'grid', gap: 20, background: '#141416', boxShadow: '0 0 0 2px #ffffff1f, 0 24px 60px #0000006b' }}>
          {brand.keys.map((k, i) => <div key={i} style={{ ...type(108), height: 240, borderRadius: 44, background: 'linear-gradient(#38383c, #2a2a2d)', boxShadow: 'inset 0 2px 0 #ffffff24, 0 6px 0 #0a0a0b', display: 'grid', placeItems: 'center' }}>{k}</div>)}
          <div style={{ height: 262, borderRadius: 44, background: color.accent, boxShadow: `inset 0 2px 0 #ffffff4d, 0 6px 0 ${color.dark}` }} />
        </div>
      </Fill>
  );
  const own = Math.max(196, HALF * 2 + 30);
  return (
    <Fill bg={dawn()}>
      <div style={{ ...middle, right: 1920 - CX - own / 2 - 20, top: CY, height: 248, padding: 20, boxSizing: 'border-box', borderRadius: 50, display: 'flex', gap: 16, background: '#141416', boxShadow: '0 0 0 2px #ffffff1f, 0 24px 60px #0000006b' }}>
        {brand.keys.map((k, i) => <div key={i} style={{ ...type(86), width: 190, borderRadius: 34, background: 'linear-gradient(#38383c, #2a2a2d)', boxShadow: 'inset 0 2px 0 #ffffff24, 0 6px 0 #0a0a0b', display: 'grid', placeItems: 'center' }}>{k}</div>)}
        <div style={{ width: own, borderRadius: 34, background: color.accent, boxShadow: `inset 0 2px 0 #ffffff4d, 0 6px 0 ${color.dark}` }} />
      </div>
    </Fill>
  );
};
/** A soundwave of small squares, larger where the light falls. */
const Wave = ({ g, bright }: P & { bright?: boolean }) => {
  const step = 12;
  const d = ['', '', '', ''];
  for (let x = 0; x < W; x += step) {
    const u = (x - CX) / CX;
    const y0 = CY - 250 - (tall ? 60 : 0) + 560 * u * u * (1.1 - 0.35 * u * u) + 30 * Math.sin(x / 34 + g / 6) * Math.cos(x / 131);
    for (let y = 0; y < H; y += step) {
      const v = Math.exp(-(((y - y0) / (y < y0 ? 80 : 150)) ** 2)) * (0.8 + 0.2 * Math.sin(x / 9));
      const q = Math.min(3, Math.floor(v * 4.4));
      const s = 3 + q * 2.4;
      d[q] += `M${x} ${y}h${s}v${s}h-${s}z`;
    }
  }
  const tones = bright ? [color.dark + '66', color.bright, color.soft, color.pale] : [color.deep, color.dark, color.accent, color.bright];
  return <Fill bg={bright ? color.accent : color.darkest}><svg width={W} height={H}>{d.map((p, i) => <path key={i} d={p} fill={tones[i]} />)}</svg></Fill>;
};
const Marquee = ({ g }: P) => tall ? (
  <Fill bg={color.accent}>
    {[-40, 310, 1270, 1620].map((top, i) => <div key={top} style={{ ...type(330, color.deep), position: 'absolute', whiteSpace: 'pre', top, left: i % 2 ? -1900 + g * 4 : -300 - i * 420 - g * 4 }}>{`${brand.domain}  `.repeat(5)}</div>)}
  </Fill>
) : (
  <Fill bg={color.accent}>
    {[-1, 1].map((side) => <div key={side} style={{ ...type(330, color.deep), position: 'absolute', whiteSpace: 'pre', top: side < 0 ? -170 : 890, left: side < 0 ? -520 - g * 4 : -1400 + g * 4 }}>{`${brand.domain}  `.repeat(5)}</div>)}
  </Fill>
);
const Lines = ({ g }: P) => (
  <Fill bg={color.night}>
    <svg width={W} height={H} fill="none" stroke="#fff" strokeWidth="2" opacity="0.24">
      {Array.from({ length: tall ? 80 : 46 }, (_, i) => <path key={i} d={Array.from({ length: 81 }, (_, k) => `${k ? 'L' : 'M'}${k * 24} ${(i * 25 - 20 + 27 * Math.sin((k * 24) / 108 + i / 7 - g / 10)).toFixed(1)}`).join('')} />)}
    </svg>
  </Fill>
);
const Hills = ({ zoom = 1, blur = 0, wide = !tall }: { zoom?: number; blur?: number; wide?: boolean }) => <Img src={file(wide ? 'beach-day.png' : 'beach-day-tall.png')} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', imageRendering: blur ? undefined : 'pixelated', transform: `scale(${zoom})`, filter: blur ? `blur(${blur}px)` : undefined }} />;
const Words = () => tall ? (
  <Fill bg={color.accent}>
    {brand.topics.map((w, i) => {
      const row = i < 4 ? i - 4 : i - 3;
      return <At key={i} y={CY + row * 172 + Math.sign(row) * 30} style={{ ...type(140, color.on), opacity: [1, 1, 0.6, 0.35][Math.abs(row) - 1] }}>{w}</At>;
    })}
  </Fill>
) : (
  <Fill bg={color.accent}>
    {brand.topics.map((w, i) => {
      const row = i < 4 ? i - 4 : i - 3; // four above the logo, four below
      return <div key={i} style={{ ...type(fit(w, 78, 1880 - LEFT), color.on), ...middle, left: LEFT, top: CY + row * 114 + Math.sign(row) * Math.max(0, MARK_H / 2 - 62), opacity: [1, 1, 0.6, 0.35][Math.abs(row) - 1] }}>{w}</div>;
    })}
  </Fill>
);
const Orbit = ({ f }: P) => (
  <Fill bg={color.night}>
    {[0, 6, 1, 2, 7, 3, 4, 8, 5].map((n, i) => {
      const icon = brand.icons[n];
      const a = (i / brand.icons.length) * Math.PI * 2 + f / 50 - 0.3;
      return <At key={i} x={CX + (tall ? 385 : 565) * Math.cos(a)} y={CY + (tall ? 640 : 385) * Math.sin(a)}><Tile icon={icon} size={(icon.includes('.') ? 210 : 168) * (tall ? 1.15 : 1)} {...tile(i)} style={{ transform: `rotate(${[-12, 8, -5, 11, -8, 6, -10, 7, 12][i]}deg)` }} /></At>;
    })}
  </Fill>
);
const Terminal = ({ f, len }: P) => {
  const rest = brand.command.length * 0.65; // already typed when the scene cuts in
  const size = Math.min(62, (tall ? 920 : 1500) / (0.6 * Math.max(...brand.command.split('\n').map((l) => l.length))));
  return (
    <Fill bg={color.night}>
      <div style={{ position: 'absolute', left: tall ? 70 : 120, top: tall ? 640 : 250, transform: 'rotate(-7deg)', transformOrigin: '0 0', whiteSpace: 'pre', fontFamily: mono, fontStyle: 'italic', fontWeight: 600, fontSize: size, lineHeight: 1.5, color: color.bright }}>
        {brand.command.slice(0, Math.ceil(rest + (brand.command.length - rest) * (f / (len - 1))))}<span style={{ background: color.soft }}> </span>
      </div>
      <AbsoluteFill style={{ background: 'repeating-linear-gradient(#0000 0 4px, #0000003d 4px 7px)' }} />
    </Fill>
  );
};
const List = ({ f, len }: P) => {
  if (tall) return (
    <Fill bg={color.panel}>
      <At style={{ width: 960, height: 290, borderRadius: 60, background: '#ffffff12' }} />
      {brand.rows.map((row, i) => (
        <At key={i} y={CY + [-590, -330, 330, 590][i] + 10 - (10 * f) / len} style={{ width: 960, height: 230, borderRadius: 50, background: '#ffffff0a' }}>
          <div style={{ position: 'absolute', left: 38, top: 38 }}><Tile icon={row.icon} size={154} {...tile(i)} /></div>
          <div style={{ ...middle, left: 232, top: 115, display: 'grid', gap: 24 }}><span style={text(fit(row.title, 60, 690, brand.fonts.body, 600), '#fff', 600)}>{row.title}</span><span style={text(fit(row.text, 44, 690, brand.fonts.body, 500), '#b3a9c9')}>{row.text}</span></div>
        </At>
      ))}
    </Fill>
  );
  const own = { title: brand.name, text: brand.domain, icon: '' };
  const x = CX + Math.max(HALF, 68) + 50;
  return (
    <Fill bg={color.panel}>
      <div style={{ position: 'absolute', left: CX - Math.max(HALF, 68) - 42, top: CY - 116, width: 1080, height: 232, borderRadius: 38, background: '#ffffff12' }} />
      {[...brand.rows.slice(0, 2), own, ...brand.rows.slice(2)].map((row, i) => {
        const y = CY + (i - 2) * 222 + (i === 2 ? 0 : 8 - (8 * f) / len);
        return (
          <div key={i}>
            {row.icon && <At y={y}><Tile icon={row.icon} size={row.icon.includes('.') ? 176 : 136} {...tile(i > 2 ? i - 1 : i)} /></At>}
            <div style={{ ...middle, left: x, top: y, display: 'grid', gap: 20 }}><span style={text(50, '#fff', 600)}>{row.title}</span><span style={text(fit(row.text, 36, 1880 - x, brand.fonts.body, 500), '#98989f')}>{row.text}</span></div>
          </div>
        );
      })}
    </Fill>
  );
};
const Dock = () => tall ? (
  <Fill bg={color.deep}>
    <Hills zoom={1.25} blur={26} />
    {[0, 1, 2, 3, -1, 4, 5, 6, 8].map((n, i) => {
      const icon = brand.icons[n];
      return <At key={i} x={CX + ((i % 3) - 1) * 320} y={CY + (Math.floor(i / 3) - 1) * 390}>{icon ? <Tile icon={icon} size={icon.includes('.') ? 256 : 220} {...(i % 2 ? { bg: '#fff', ink: color.dark } : tile(i / 2))} style={{ boxShadow: '0 12px 28px #0004' }} /> : <LogoTile />}</At>;
    })}
    <At y={CY + 170} style={type(62, color.ink)}>{brand.name}</At>
  </Fill>
) : (
  <Fill bg={color.deep}>
    <Hills zoom={1.25} blur={26} />
    <div style={{ position: 'absolute', left: 66, right: 66, top: CY - 168, height: 372, borderRadius: 92, background: '#ffffff45', boxShadow: 'inset 0 0 0 3px #ffffff8c, 0 30px 80px #0006' }} />
    {[...brand.icons.slice(0, 3), '', ...brand.icons.slice(3, 6)].map((icon, i) => <At key={i} x={CX + (i - 3) * 246}>{icon ? <Tile icon={icon} size={icon.includes('.') ? 226 : 200} {...(i % 2 ? { bg: '#fff', ink: color.dark } : tile(i / 2))} style={{ boxShadow: '0 12px 28px #0004' }} /> : <LogoTile />}</At>)}
    <div style={{ position: 'absolute', left: CX - 7, top: CY + 162, width: 14, height: 14, borderRadius: 7, background: color.darkest }} />
    <At y={CY - 268} style={{ ...type(fit(brand.name, 62, 900), color.ink), padding: '36px 56px', borderRadius: 40, background: '#fff' }}>{brand.name}</At>
    <div style={{ position: 'absolute', left: CX - 20, top: CY - 202, borderLeft: '20px solid #0000', borderRight: '20px solid #0000', borderTop: '22px solid #fff' }} />
  </Fill>
);
/** The app's own Home on an Android phone. The logo in its header sits where the logo is pinned. */
const PW = 1000, PK = PW / 780, STATUS = 84;
const Device = ({ shot, left, top }: { shot: string; left: number; top: number }) => (
  <div style={{ position: 'absolute', left: left - 22, top: top - 22, width: PW + 44, height: 2300, borderRadius: 120, background: '#0b0b0d', boxShadow: 'inset 0 0 0 5px #55555a, 0 40px 90px #0006' }}>
    <div style={{ position: 'absolute', inset: 22, borderRadius: 100, overflow: 'hidden', background: '#111214' }}>
      <Img src={file(shot)} style={{ position: 'absolute', left: 0, top: STATUS, width: PW, maxWidth: 'none' }} />
      <div style={{ ...text(34, '#fff', 600), position: 'absolute', left: 64, top: 34 }}>9:41</div>
      <div style={{ position: 'absolute', left: PW / 2 - 23, top: 26, width: 46, height: 46, borderRadius: 23, background: '#000' }} />
      <svg width="104" height="34" viewBox="0 0 104 34" fill="#fff" style={{ position: 'absolute', right: 60, top: 34 }}><path d="M0 9Q22 -8 44 9L22 34Z" /><rect x="68" y="5" width="20" height="29" rx="5" /><rect x="74" y="1" width="8" height="6" rx="2" /></svg>
    </div>
  </div>
);
const Phone = ({ f }: P) => {
  if (tall) return (
    <Fill bg={color.accent}>
      <At y={CY - 420} style={{ ...type(158, color.on), lineHeight: 1.05, textAlign: 'center' }}>Open a shell,<br />grab a file.</At>
      <div style={{ position: 'absolute', left: CX - 460, top: CY + 190 + 60 * (1 - progress(f, 0, 14)), width: PW, transform: 'scale(.92)', transformOrigin: '0 0' }}><Device shot="phone.png" left={0} top={0} /></div>
    </Fill>
  );
  const [left, top] = [CX - 64 * PK, CY - STATUS - 83.3 * PK];
  const rise = 1 - progress(f, 0, 14);
  return <Fill bg={color.accent}><div style={{ ...type(112, color.on), position: 'absolute', left: 90, top: CY + 40 * rise, lineHeight: 1.02, transform: 'translateY(-50%)' }}>Open a shell,<br />grab a file.</div><Device shot="phone.png" left={left} top={top} /></Fill>;
};
/** The product so close that it fills the frame: its own first screen, tilted and lit in the brand colour. */
const Closeup = ({ f, len }: P) => (
  <Fill bg={color.accent}>
    <AbsoluteFill style={{ perspective: 1600 }}><Img src={file(brand.closeup)} style={{ position: 'absolute', left: tall ? -960 : -260, top: tall ? -420 : -240, width: tall ? 3200 : 2440, maxWidth: 'none', transform: `rotateX(24deg) rotateZ(-9deg) scale(${1.12 + (0.05 * f) / len})`, filter: 'grayscale(1) contrast(1.15)' }} /></AbsoluteFill>
    <AbsoluteFill style={{ background: color.accent, mixBlendMode: 'multiply' }} />
    <At><div style={{ width: 300, height: 300, borderRadius: 68, background: color.accent }} /></At>
  </Fill>
);
/** The app on a tablet, pinned by the logo in its header. */
const Tablet = ({ f, len }: P) => {
  if (tall) return (
    <Fill bg={color.accent}>
      <At y={CY - 420} style={{ ...type(158, color.on), lineHeight: 1.05, textAlign: 'center' }}>At home<br />on a tablet.</At>
      <div style={{ position: 'absolute', left: 30, top: CY + 180 - (f / len) * 14, width: 1020, height: 850, borderRadius: 54, background: '#0b0b0d', boxShadow: 'inset 0 0 0 4px #55555a, 0 40px 90px #0005' }}><Img src={file(brand.screen)} style={{ position: 'absolute', left: 24, top: 24, width: 972, maxWidth: 'none', borderRadius: 32 }} /></div>
    </Fill>
  );
  const w = 1900, k = w / 1680;
  return (
    <Fill bg={color.accent}>
      <div style={{ ...type(112, color.on), position: 'absolute', left: 70, top: CY, lineHeight: 1.02, transform: `translate(${(f / len) * 14}px, -50%)` }}>At home<br />on a<br />tablet.</div>
      <div style={{ position: 'absolute', left: CX - 331.8 * k - 34, top: CY - 84 * k - 34, width: w + 68, height: 1640, borderRadius: 70, background: '#0b0b0d', boxShadow: 'inset 0 0 0 5px #55555a, 0 40px 90px #0005' }}><Img src={file(brand.screen)} style={{ position: 'absolute', left: 34, top: 34, width: w, maxWidth: 'none', borderRadius: 38 }} /></div>
    </Fill>
  );
};
/** The headline on two lines of about the same length. */
const Split = ({ size, room, ink, second = ink, style }: { size: number; room: number; ink: string; second?: string; style?: CSSProperties }) => {
  const words = brand.headline.split(' ');
  const cut = words.map((_, i) => i + 1).slice(0, -1).sort((a, b) => Math.abs(words.slice(0, a).join(' ').length * 2 - brand.headline.length) - Math.abs(words.slice(0, b).join(' ').length * 2 - brand.headline.length))[0] ?? words.length;
  const lines = [words.slice(0, cut).join(' '), words.slice(cut).join(' ')];
  return <div style={{ ...type(Math.min(...lines.filter(Boolean).map((l) => fit(l, size, room))), ink), ...style }}>{lines[0]}<br /><span style={{ color: second }}>{lines[1]}</span></div>;
};
const Tagline = ({ f, g }: P) => (
  <Fill bg={color.night}>
    <svg width={W} height={H} fill="#fff">
      {Array.from({ length: 48 * 48 }, (_, i) => {
        const [x, y] = [(i % 48) * 40 + 12, Math.floor(i / 48) * 40 + 12];
        return <rect key={i} x={x} y={y} width="16" height="16" rx="3" opacity={0.022 + 0.05 * Math.max(0, Math.sin(x / 260 + y / 190 - g / 14))} />;
      })}
    </svg>
    {tall ? <>
      <At y={CY + 225} style={type(200)}>{brand.name}</At>
      <Split size={96} room={960} ink="#fff" style={{ position: 'absolute', width: '100%', top: CY + 370, textAlign: 'center', lineHeight: 1.3, opacity: progress(f, -6, 14) }} />
    </> : <>
    <div style={{ ...type(fit(brand.name, 122, 1860 - CX - HALF - 42)), ...middle, left: CX + HALF + 42, top: CY }}>{brand.name}</div>
    <Split size={66} room={1880 - LEFT} ink="#fff" style={{ position: 'absolute', left: LEFT, top: 706, lineHeight: 1.5, opacity: progress(f, -6, 14) }} />
    </>}
  </Fill>
);
const Ascii = ({ f, len, ascii }: P & { ascii: string[] }) => {
  const fill = Math.min(1, 1300 / (ascii.length * 17));
  return (
    <Fill bg={color.accent}>
      <pre style={{ position: 'absolute', left: CX, top: CY, margin: 0, transform: `translate(-50%, -50%) scale(${fill * (0.85 + travel(f, 0, len * 1.5))})`, fontFamily: mono, fontWeight: 700, fontSize: 17, lineHeight: '17px', color: color.deep, maskImage: 'radial-gradient(34% 30% at 50% 50%, #0000 55%, #000)' }}>{ascii.join('\n')}</pre>
      <At y={CY + 185}><div style={{ width: 1240, height: 220, background: `radial-gradient(closest-side, ${color.accent} 62%, #0000)` }} /></At>
      <At y={CY + (tall ? 225 : 185)} style={type(fit(brand.shout, tall ? 136 : 104, 1700), color.on)}>{brand.shout}</At>
    </Fill>
  );
};
const CARD = { w: 252, h: 336, gap: 14 };
const skins = (i: number) => [{ bg: color.pale, ink: color.deep }, tile(i), { bg: color.dark, ink: color.soft }];
const ripple = (ink: string, w: number) => <svg width={w} height="34" fill="none" stroke={ink} strokeWidth="3">{[6, 17, 28].map((y) => <path key={y} d={`M0 ${y}${`q${w / 48} -9 ${w / 24} 0t${w / 24} 0`.repeat(12)}`} />)}</svg>;
const Cards = ({ f }: P) => {
  const dark = f >= CARDS_DARK;
  return (
    <Fill bg={dark ? color.night : color.deep}>
      {(tall ? [-3, -2, -1, 0, 1, 2, 3] : [-1, 0, 1]).map((r) => Array.from({ length: 13 }, (_, i) => {
        const k = i - 6;
        const centre = r === 0 && k === 0;
        const x = CX + (k + (r % 2 ? 0.5 : 0)) * (CARD.w + CARD.gap) + (centre ? 0 : f * 3 - 20);
        const y = CY + r * (CARD.h + CARD.gap);
        const roll = random(`${r}${i}${Math.floor(f / 4)}`);
        const skin = centre ? { bg: dark ? '#151517' : color.accent, ink: dark ? '#55555a' : color.dark } : skins(i)[Math.floor(roll * 3)];
        if (r === 0 && !centre && Math.abs(x - CX) < CARD.w * 0.9) return null;
        if (dark && !centre && roll > 0.42) {
          return roll > 0.78 ? null : <At key={`${r}${i}`} x={x} y={y}>{roll > 0.6 ? ripple(roll > 0.7 ? color.bright : '#77777d', 200) : <span style={{ ...text(fit(brand.words[i % 4], 42, 190), color.night, 600), padding: '12px 24px', background: roll > 0.5 ? color.bright : '#8e8e93' }}>{brand.words[i % 4]}</span>}</At>;
        }
        return (
          <At key={`${r}${i}`} x={x} y={y} style={{ width: CARD.w, height: CARD.h, borderRadius: 18, background: skin.bg, boxShadow: `inset 0 0 0 8px ${skin.bg}, inset 0 0 0 11px ${skin.ink}66` }}>
            <div style={{ ...text(22, skin.ink, 600), display: 'flex', justifyContent: 'space-between', padding: '26px 28px 0' }}><span>{brand.name}</span><span>{String(((i * 3 + r + 12) % 11) + 1).padStart(2, '0')}</span></div>
            {!centre && <Tile icon={brand.icons[(i * 2 + r + 1 + brand.icons.length) % brand.icons.length]} size={184} bg="none" ink={skin.ink} style={{ margin: '14px auto 0', boxShadow: 'none' }} />}
            <div style={{ position: 'absolute', left: 28, bottom: 24 }}>{ripple(skin.ink, CARD.w - 56)}</div>
          </At>
        );
      }))}
    </Fill>
  );
};
const TILE = { w: 600, h: 390, gap: 22 };
const Frame = ({ bg, children }: { bg: string; children: ReactNode }) => <div style={{ width: TILE.w, height: TILE.h, borderRadius: 20, overflow: 'hidden', position: 'relative', flexShrink: 0, background: bg }}>{children}</div>;
const Strips = ({ f }: P) => {
  const run = 620 * (1 - progress(f, 0, 34)); // fast in, then settling
  const smear = Math.min(14, run / 24);
  const shots = brand.shots.map((s) => <Frame key={s} bg="#fff"><Img src={file(s)} style={{ width: '100%', maxWidth: 'none' }} /></Frame>);
  const poster = <Frame key="logo" bg={color.deep}><Hills wide /><At x={300} y={195}><Mark size={Math.min(200, 300 / ratio)} on="accent" /></At></Frame>;
  const reel = [...shots.slice(0, 2), poster, ...shots.slice(2)];
  const long = Array.from({ length: 10 }, (_, i) => i);
  return (
    <Fill bg={color.accent}>
      <svg width="0" height="0"><filter id="smear" x="-5%" width="110%"><feGaussianBlur stdDeviation={`${smear.toFixed(1)} 0`} /></filter></svg>
      {(tall ? [-1, 1, -1, 1] : [-1, 1]).map((side, n) => (
        <div key={n} style={{ position: 'absolute', top: tall ? [-40, 372, 1376, 1788][n] : side < 0 ? -34 : 774, left: side < 0 ? -420 - run - f : -760 + run + f, display: 'flex', gap: TILE.gap, filter: smear > 0.4 ? 'url(#smear)' : undefined }}>
          {long.map((i) => <div key={i} style={{ display: 'contents' }}>{reel[(i + (side < 0 ? 0 : 2)) % reel.length]}</div>)}
        </div>
      ))}
      {tall ? <Split size={118} room={960} ink={color.on} style={{ position: 'absolute', width: '100%', top: CY + 124, textAlign: 'center', lineHeight: 1.08 }} /> : <At y={CY + 150} style={type(fit(brand.headline, 84, 1780), color.on)}>{brand.headline}</At>}
    </Fill>
  );
};
const NAME_GAP = 36;
const nameSize = () => fit(brand.name, tall ? 200 : 132, 1300);
const slide = (f: number) => travel(f, 2, 26) * ((widthOf(brand.name, nameSize()) * 0.97 + NAME_GAP) / 2);
/** Night on Shelly's beach. The name lands, then the crab climbs up to wave. */
const Name = ({ f, len }: P) => (
  <Fill bg={color.night}>
    <Img src={file(tall ? 'beach-night-tall.png' : 'beach-night.png')} style={{ position: 'absolute', inset: 0, width: '100%', transform: `scale(${1.04 - (0.04 * f) / len})` }} />
    <div style={{ ...type(nameSize()), ...middle, lineHeight: 1.4, paddingRight: 12, left: CX + HALF + NAME_GAP - slide(f), top: CY, clipPath: `inset(0 ${(1 - travel(f, 2, 26)) * 100}% 0 0)` }}>{brand.name}</div>
    <At y={CY - (tall ? 230 : 172)} style={{ ...text(tall ? 68 : 50, '#fff', 600), opacity: progress(f, 20, 18) }}>{brand.headline}</At>
    <At y={CY + (tall ? 248 : 150)} style={{ ...text(fit(brand.footer, tall ? 62 : 46, tall ? 960 : 1500, brand.fonts.body, 500), '#d9c6ff'), opacity: progress(f, 26, 20) }}>{brand.footer}</At>
    <Img src={file('crab-home.png')} style={{ position: 'absolute', left: CX - (tall ? 240 : 165), top: (tall ? 1300 : 745) + (tall ? 640 : 400) * (1 - progress(f, 18, 26)), width: tall ? 480 : 330, transformOrigin: '50% 90%', transform: `rotate(${f > 40 ? 3 * Math.sin((f - 40) / 6) : 0}deg)` }} />
  </Fill>
);

const words = brand.words.map((w, i) => () => <Lockup bg={[color.accent, color.night, color.canvas, color.accent][i]} ink={[color.on, '#fff', color.ink, color.on][i]}>{w}</Lockup>);
const Dawn = () => <Fill bg={dawn()} />;
/** Each scene, and what the pinned logo stands on there. null: the scene shows the logo in that spot itself. */
const scenes: Record<SceneId, [scene: (p: P & { ascii: string[] }) => ReactNode, on: Ground | null]> = {
  build: [Build, null], dawn: [Dawn, 'accent'], field: [Field, 'light'], chips: [Chips, 'light'], night: [() => <Lockup bg={color.night}>{brand.name}</Lockup>, 'dark'], keys: [Keys, 'accent'],
  wave: [Wave, 'dark'], marquee: [Marquee, 'accent'], lines: [Lines, 'dark'], word1: [words[0], 'accent'], word2: [words[1], 'dark'], word3: [words[2], 'light'], word4: [words[3], 'accent'],
  waveBright: [(p) => <Wave {...p} bright />, 'accent'], hills: [({ f, len }) => <Fill bg={color.deep}><Hills zoom={1.01 + (0.02 * f) / len} /></Fill>, 'accent'], words: [Words, 'accent'], orbit: [Orbit, 'dark'],
  terminal: [Terminal, 'dark'], list: [List, 'dark'], ends: [() => <Lockup bg={color.accent} ink={color.on}>{brand.ends}</Lockup>, 'accent'], dock: [Dock, null], phone: [Phone, null], dawnAgain: [Dawn, 'accent'],
  closeup: [Closeup, 'accent'], laptop: [Tablet, null], tagline: [Tagline, 'dark'], ascii: [Ascii, 'accent'], cards: [Cards, 'dark'], strips: [Strips, 'accent'], name: [Name, 'dark'],
};

/** Which of the palette's accents a scene stands on: 0 is the brand colour, and the rest take turns. Without a palette they are all the brand colour. */
const turns: Partial<Record<SceneId, number>> = { word4: 1, waveBright: 2, terminal: 1, phone: 2, dawnAgain: 1, closeup: 1, ascii: 2 };

export function Hook() {
  const g = useCurrentFrame();
  const [handle] = useState(() => delayRender('Loading the brand'));
  const [ascii, setAscii] = useState<string[] | null>(null);
  useEffect(() => { Promise.all([fetch(file('ascii.json')).then((r) => r.json()), fontsReady]).then(([rows]) => setAscii(rows)); }, []);
  useEffect(() => { if (ascii) continueRender(handle); }, [ascii, handle]);
  if (!ascii) return null; // sizes are measured, so nothing is drawn before the fonts are in
  const { id, at, end } = cuts.find((k) => g < k.end) ?? cuts[cuts.length - 1];
  const p = { f: g - at, g, len: end - at };
  setAccent(turns[id] ?? 0);
  const [Scene, on] = scenes[id];
  const cardsLit = id === 'cards' && p.f < CARDS_DARK;
  return (
    <AbsoluteFill style={{ background: '#000' }}>
      <Scene {...p} ascii={ascii} />
      {on && <At x={id === 'name' ? CX - slide(p.f) : CX}><Mark size={MARK_H} on={cardsLit ? 'accent' : on} /></At>}
      {brand.sound && <Audio src={file(brand.sound)} volume={(k) => Math.min(1, (total - k) / 12)} />}
    </AbsoluteFill>
  );
}
