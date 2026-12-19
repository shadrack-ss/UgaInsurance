import { router } from 'expo-router';
import { api } from '../api';
import { VerifyCode } from '../components/VerifyCode';
import { deviceId, platform, start } from '../session';
import { pending } from '../signup';

/** New phone: the PIN was right, now the SMS code proves the SIM too (SDD 5.2.1 ii). */
export default function VerifyDevice() {
  return (
    <VerifyCode purpose="new_device" appBar="Log in" heading="Confirm this phone" phone={pending.phone}
      intro={(m) => `This phone is new to your account. We sent a 6-digit code to ${m}.`}
      note="After this, the phone is remembered and only your PIN is needed."
      onTicket={async (phone, ticket) => {
        const session = await api.logIn(phone, pending.pin, await deviceId(), platform, ticket);
        pending.pin = '';
        await start(session, phone);
        router.replace('/learn');
      }} />
  );
}
