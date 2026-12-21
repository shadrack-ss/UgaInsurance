import Svg, { Circle, Path, Rect } from 'react-native-svg';
import { colors } from '../theme';

/** The line icons used on the Figma screens, drawn at 24 × 24 with a 2 px stroke. */
export type IconName =
  | 'back' | 'eye' | 'check' | 'backspace' | 'fingerprint' | 'shield' | 'sms' | 'info' | 'lock'
  | 'heart' | 'chart' | 'bell' | 'doc' | 'people' | 'clock' | 'scale' | 'globe'
  | 'next' | 'close' | 'offline' | 'learn' | 'clipboard' | 'help' | 'car' | 'home' | 'umbrella' | 'leaf' | 'menu';

export function Icon({ name, size = 20, color = colors.ink }: { name: IconName; size?: number; color?: string }) {
  const p = { stroke: color, strokeWidth: 2, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const, fill: 'none' };
  return (
    <Svg width={size} height={size} viewBox="0 0 24 24">
      {name === 'back' && <Path d="m15 18-6-6 6-6" {...p} />}
      {name === 'eye' && (<><Path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" {...p} /><Circle cx={12} cy={12} r={3} {...p} /></>)}
      {name === 'check' && <Path d="m5 12 5 5 9-10" {...p} />}
      {name === 'backspace' && <Path d="M20 12H5m6-6-6 6 6 6" {...p} />}
      {name === 'fingerprint' && (<><Path d="M12 11v4a4 4 0 0 0 2 3.5" {...p} /><Path d="M8 15v-3a4 4 0 0 1 8 0v1" {...p} /><Path d="M5 13v-1a7 7 0 0 1 14 0v2" {...p} /><Path d="M9 19.5A7 7 0 0 1 8 18" {...p} /></>)}
      {name === 'shield' && <Path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6l-8-3Z" {...p} />}
      {name === 'sms' && (<><Rect x={7} y={2} width={10} height={20} rx={2} {...p} /><Path d="M11 18h2" {...p} /></>)}
      {name === 'info' && (<><Circle cx={12} cy={12} r={9} {...p} /><Path d="M12 11v5M12 8h.01" {...p} /></>)}
      {name === 'lock' && (<><Rect x={5} y={11} width={14} height={10} rx={2} {...p} /><Path d="M8 11V7a4 4 0 0 1 8 0v4" {...p} /></>)}
      {name === 'heart' && <Path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10Z" {...p} />}
      {name === 'chart' && <Path d="M4 20h16M7 16v-5M12 16V8M17 16v-3" {...p} />}
      {name === 'bell' && <Path d="M6 16V11a6 6 0 0 1 12 0v5l2 2H4l2-2Zm4 4h4" {...p} />}
      {name === 'doc' && <Path d="M7 3h7l5 5v13H7V3Zm7 0v5h5M10 13h6M10 17h6" {...p} />}
      {name === 'people' && (<><Circle cx={9} cy={8} r={3} {...p} /><Path d="M3 20a6 6 0 0 1 12 0M16 5a3 3 0 0 1 0 6M21 20a5 5 0 0 0-3-4.6" {...p} /></>)}
      {name === 'clock' && (<><Circle cx={12} cy={12} r={9} {...p} /><Path d="M12 7v5l3 2" {...p} /></>)}
      {name === 'scale' && <Path d="M12 4v16M6 20h12M5 8h14M5 8l-3 6a3 3 0 0 0 6 0L5 8Zm14 0-3 6a3 3 0 0 0 6 0l-3-6Z" {...p} />}
      {name === 'globe' && (<><Circle cx={12} cy={12} r={9} {...p} /><Path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18" {...p} /></>)}
      {name === 'next' && <Path d="m9 18 6-6-6-6" {...p} />}
      {name === 'close' && <Path d="M6 6l12 12M18 6 6 18" {...p} />}
      {name === 'offline' && <Path d="M2 2l20 20M8.5 16.5a5 5 0 0 1 7 0M5 13a10 10 0 0 1 5.2-2.8M19 13a10 10 0 0 0-2.4-1.7M2 8.8a15 15 0 0 1 4.2-2.6M22 8.8A15 15 0 0 0 10.7 5M12 20h.01" {...p} />}
      {name === 'learn' && <Path d="M4 5a2 2 0 0 1 2-2h12v15H6a2 2 0 0 0-2 2V5Zm0 15a2 2 0 0 0 2 2h12v-4" {...p} />}
      {name === 'clipboard' && (<><Rect x={5} y={4} width={14} height={17} rx={2} {...p} /><Path d="M9 4V3h6v1M9 11h6M9 15h4" {...p} /></>)}
      {name === 'help' && (<><Circle cx={12} cy={12} r={9} {...p} /><Path d="M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .9-1 1.6V14M12 17h.01" {...p} /></>)}
      {name === 'car' && (<><Path d="M5 17H3v-5l2-5h14l2 5v5h-2M5 12h14" {...p} /><Circle cx={7.5} cy={17} r={2} {...p} /><Circle cx={16.5} cy={17} r={2} {...p} /></>)}
      {name === 'menu' && <Path d="M4 7h16M4 12h16M4 17h16" {...p} />}
      {name === 'home' && <Path d="M3 11 12 4l9 7M5 10v10h14V10M10 20v-6h4v6" {...p} />}
      {name === 'umbrella' && <Path d="M12 3a9 9 0 0 1 9 9H3a9 9 0 0 1 9-9Zm0 9v7a2 2 0 0 1-4 0" {...p} />}
      {name === 'leaf' && <Path d="M5 19c0-9 6-14 15-14 0 9-5 15-14 15M5 19l7-7" {...p} />}
    </Svg>
  );
}

/** The filled icons used on benefit tiles: solid shapes, drawn in one colour (white on a solid circle). */
export type SolidIconName = 'heart' | 'clock' | 'people' | 'shield' | 'umbrella' | 'cross';

export function SolidIcon({ name, size = 28, color = '#ffffff' }: { name: SolidIconName; size?: number; color?: string }) {
  const f = { fill: color };
  const line = { stroke: color, strokeWidth: 2.4, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const, fill: 'none' };
  return (
    <Svg width={size} height={size} viewBox="0 0 24 24" accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
      {name === 'heart' && <Path {...f} d="M12 21.3 10.6 20C5.4 15.3 2 12.2 2 8.5 2 5.4 4.4 3 7.5 3c1.7 0 3.4.8 4.5 2.1C13.1 3.8 14.8 3 16.5 3 19.6 3 22 5.4 22 8.5c0 3.7-3.4 6.8-8.6 11.5z" />}
      {name === 'clock' && (<><Circle cx={12} cy={12} r={10} {...f} /><Path d="M12 6.5V12l3.8 2.3" stroke="#0f2a2e" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" fill="none" opacity={0.65} /></>)}
      {name === 'people' && (<><Circle cx={9} cy={8} r={3.6} {...f} /><Path {...f} d="M2 20.5C2 17 5.1 14.2 9 14.2s7 2.8 7 6.3z" /><Circle cx={17.5} cy={9} r={2.8} {...f} /><Path {...f} d="M17.5 14.2c2.8 0 5 1.9 5 4.8v1.5H18c0-2.2-.7-4.1-2-5.4.4-.5 1-.9 1.5-.9z" /></>)}
      {name === 'shield' && (<><Path {...f} d="M12 2 20 5v6.2c0 5-3.4 9.3-8 10.8-4.6-1.5-8-5.8-8-10.8V5z" /><Path d="m8.3 12.2 2.7 2.7 4.8-5.3" stroke="#0f2a2e" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" fill="none" opacity={0.65} /></>)}
      {name === 'umbrella' && (<><Path {...f} d="M12 3C6.5 3 2.5 7 2.2 12h19.6C21.5 7 17.5 3 12 3z" /><Path {...line} d="M12 12v6.2a2.3 2.3 0 0 0 4.6 0" /></>)}
      {name === 'cross' && <Path {...f} d="M9.5 3h5v6.5H21v5h-6.5V21h-5v-6.5H3v-5h6.5z" />}
    </Svg>
  );
}
