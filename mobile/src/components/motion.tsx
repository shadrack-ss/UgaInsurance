import { ReactNode, useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, Pressable, PressableProps, StyleProp, View, ViewStyle } from 'react-native';

/**
 * Small, quick movements that make the app feel alive: things slide in, buttons give under the thumb, bars fill.
 * Each is short (under half a second) and carries no meaning of its own, so nothing depends on seeing it. A person
 * who has asked the phone to reduce motion gets none of it: every piece here checks that first.
 */
export function useReduceMotion(): boolean {
  const [reduce, setReduce] = useState(false);
  useEffect(() => {
    let live = true;
    AccessibilityInfo.isReduceMotionEnabled().then((r) => live && setReduce(r)).catch(() => undefined);
    const sub = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduce);
    return () => { live = false; sub.remove(); };
  }, []);
  return reduce;
}

/** Fades and rises into place when it first appears; give each item a larger `delay` to make a gentle cascade. */
export function FadeIn({ children, delay = 0, style }: { children: ReactNode; delay?: number; style?: StyleProp<ViewStyle> }) {
  const reduce = useReduceMotion();
  const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (reduce) { v.setValue(1); return; }
    Animated.timing(v, { toValue: 1, duration: 450, delay, easing: Easing.out(Easing.cubic), useNativeDriver: true }).start();
  }, [reduce, delay, v]);
  return (
    <Animated.View style={[style, { opacity: v, transform: [{ translateY: v.interpolate({ inputRange: [0, 1], outputRange: [16, 0] }) }] }]}>
      {children}
    </Animated.View>
  );
}

/** A pressable that shrinks a little while held and springs back, so a tap feels like it landed. */
export function Press({ children, style, scaleTo = 0.97, ...rest }: PressableProps & { style?: StyleProp<ViewStyle>; scaleTo?: number; children: ReactNode }) {
  const reduce = useReduceMotion();
  const s = useRef(new Animated.Value(1)).current;
  const to = (value: number) => { if (!reduce) Animated.spring(s, { toValue: value, speed: 40, bounciness: 6, useNativeDriver: true }).start(); };
  return (
    <Pressable {...rest} onPressIn={(e) => { to(scaleTo); rest.onPressIn?.(e); }} onPressOut={(e) => { to(1); rest.onPressOut?.(e); }}>
      <Animated.View style={[style, { transform: [{ scale: s }] }]}>{children}</Animated.View>
    </Pressable>
  );
}

/** A bar that grows to its value instead of jumping. `percent` is 0 to 100. */
export function GrowBar({ percent, track, fill, height = 8 }: { percent: number; track: string; fill: string; height?: number }) {
  const reduce = useReduceMotion();
  const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (reduce) { v.setValue(percent); return; }
    Animated.timing(v, { toValue: percent, duration: 700, easing: Easing.out(Easing.cubic), useNativeDriver: false }).start();
  }, [percent, reduce, v]);
  return (
    <View style={{ height, borderRadius: height / 2, backgroundColor: track, overflow: 'hidden' }}>
      <Animated.View style={{ height, borderRadius: height / 2, backgroundColor: fill,
        width: v.interpolate({ inputRange: [0, 100], outputRange: ['2%', '100%'], extrapolate: 'clamp' }) }} />
    </View>
  );
}

/** Springs from small to full size when it appears, for a moment worth noticing (a right answer, a finished cover). */
export function Pop({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const reduce = useReduceMotion();
  const v = useRef(new Animated.Value(reduce ? 1 : 0.6)).current;
  useEffect(() => {
    if (reduce) { v.setValue(1); return; }
    Animated.spring(v, { toValue: 1, speed: 12, bounciness: 14, useNativeDriver: true }).start();
  }, [reduce, v]);
  return <Animated.View style={[style, { transform: [{ scale: v }], opacity: v.interpolate({ inputRange: [0.6, 1], outputRange: [0, 1] }) }]}>{children}</Animated.View>;
}

const CONFETTI = ['#276b66', '#d4520a', '#e0a800', '#2f8f83', '#f08a3c', '#0f2a2e'];

/**
 * A two-second burst of coloured paper that falls over the screen, for a moment worth celebrating. It sits on top of
 * the page, ignores touches, removes itself when done, and does not play at all when the phone is set to reduce
 * motion. The pieces are made once, with fixed random starts, so a re-render never restarts it.
 */
export function Confetti({ pieces = 36 }: { pieces?: number }) {
  const reduce = useReduceMotion();
  const [done, setDone] = useState(false);
  const { current: items } = useRef(Array.from({ length: pieces }, (_, i) => ({
    v: new Animated.Value(0),
    left: Math.random() * 100,
    drift: (Math.random() - 0.5) * 120,
    delay: Math.random() * 500,
    spin: (Math.random() < 0.5 ? -1 : 1) * (360 + Math.random() * 360),
    size: 7 + Math.random() * 7,
    color: CONFETTI[i % CONFETTI.length],
    long: Math.random() < 0.5,
  })));
  useEffect(() => {
    if (reduce) { setDone(true); return; }
    Animated.parallel(items.map((it) => Animated.timing(it.v, {
      toValue: 1, duration: 1700 + Math.random() * 700, delay: it.delay, easing: Easing.in(Easing.quad), useNativeDriver: true,
    }))).start(() => setDone(true));
  }, [reduce, items]);
  if (done) return null;
  return (
    <View pointerEvents="none" style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, overflow: 'hidden' }}
      accessibilityElementsHidden>
      {items.map((it, i) => (
        <Animated.View key={i} style={{
          position: 'absolute', top: -20, left: `${it.left}%`, width: it.long ? it.size * 0.5 : it.size, height: it.long ? it.size * 1.6 : it.size,
          backgroundColor: it.color, borderRadius: 2,
          opacity: it.v.interpolate({ inputRange: [0, 0.05, 0.85, 1], outputRange: [0, 1, 1, 0] }),
          transform: [
            { translateY: it.v.interpolate({ inputRange: [0, 1], outputRange: [0, 760] }) },
            { translateX: it.v.interpolate({ inputRange: [0, 1], outputRange: [0, it.drift] }) },
            { rotate: it.v.interpolate({ inputRange: [0, 1], outputRange: ['0deg', `${it.spin}deg`] }) },
          ],
        }} />
      ))}
    </View>
  );
}
