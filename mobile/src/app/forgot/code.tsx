import { router, useLocalSearchParams } from 'expo-router';
import { TextLink } from '../../components/ui';
import { VerifyCode } from '../../components/VerifyCode';
import { pending } from '../../signup';

/** Figma 37b · Forgot PIN: confirm it’s you. */
export default function ForgotCode() {
  const { phone } = useLocalSearchParams<{ phone?: string }>();
  return (
    <VerifyCode purpose="reset_pin" appBar="Reset your PIN" heading="Confirm it’s you" phone={phone || undefined}
      intro={(m) => m ? `We sent a 6-digit code to ${m}. Then you choose a new PIN.` : 'We send a 6-digit code by SMS. Then you choose a new PIN.'}
      note="Your policies, payments and claims stay as they are."
      onTicket={(p, ticket) => { pending.phone = p; router.replace({ pathname: '/forgot/pin', params: { ticket } }); }}
      footer={<TextLink label="Back to log in" onPress={() => router.back()} />} />
  );
}
