import { router } from 'expo-router';
import { useState } from 'react';
import { Body, Button, Field, Note, Screen, Title } from '../../components/ui';
import { signUp } from '../../signup';

/** Figma 07b · Sign up: your name (FR-A-01). */
export default function SignUpName() {
  const [first, setFirst] = useState(signUp.firstName);
  const [middle, setMiddle] = useState(signUp.middleName);
  const [surname, setSurname] = useState(signUp.surname);
  const ok = first.trim().length > 0 && surname.trim().length > 0;
  return (
    <Screen title="Create your account" actions={
      <Button label="Continue" disabled={!ok} onPress={() => {
        signUp.firstName = first.trim(); signUp.middleName = middle.trim(); signUp.surname = surname.trim();
        router.push('/signup/privacy');
      }} />}>
      <Title>What is your name?</Title>
      <Body>Use the name on your National ID. Your insurer puts it on your policy and claims.</Body>
      <Field label="First name" value={first} onChange={setFirst} autoComplete="name-given" maxLength={60} autoFocus />
      <Field label="Middle name (if any)" value={middle} onChange={setMiddle} placeholder="Optional" autoComplete="name-middle" maxLength={60} />
      <Field label="Surname" value={surname} onChange={setSurname} autoComplete="name-family" maxLength={60} />
      <Note>You can correct your name later in Help › Privacy and my data.</Note>
    </Screen>
  );
}
