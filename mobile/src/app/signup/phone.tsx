import { router } from 'expo-router';
import { TextLink } from '../../components/ui';
import { VerifyCode } from '../../components/VerifyCode';
import { language } from '../../learn';
import { signUp } from '../../signup';

/** Figma 07 · Sign up (phone and SMS code). */
export default function SignUpPhone() {
  return (
    <VerifyCode purpose="register" appBar="Create your account" heading="Confirm your phone number"
      intro={() => 'We send a 6-digit code by SMS. Your number is how you log in and how we reach you about payments and claims.'}
      note="You can browse products and read every policy without an account."
      onTicket={async (phone, ticket) => {
        signUp.phone = phone;
        signUp.ticket = ticket;
        signUp.language = await language();   // chosen on the welcome screen
        router.push('/signup/name');
      }}
      footer={<TextLink label="Already have an account? Log in" onPress={() => router.push('/login')} />} />
  );
}
