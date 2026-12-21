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
