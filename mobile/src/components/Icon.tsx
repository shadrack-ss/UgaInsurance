import Svg, { Circle, Path, Rect } from 'react-native-svg';
import { colors } from '../theme';

/** The line icons used on the Figma screens, drawn at 24 × 24 with a 2 px stroke. */
export type IconName =
  | 'back' | 'eye' | 'check' | 'backspace' | 'fingerprint' | 'shield' | 'sms' | 'info' | 'lock'
  | 'heart' | 'chart' | 'bell' | 'doc' | 'people' | 'clock' | 'scale' | 'globe';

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
    </Svg>
  );
}
