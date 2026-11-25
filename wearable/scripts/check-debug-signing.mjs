import { createHash, X509Certificate } from 'node:crypto';
import { readFileSync, statSync } from 'node:fs';

// SHA-256 of the bundled aiot-toolkit 2.0.5 example public key (DER SPKI).
const exampleKeyHash = 'e786c48cd180a63312ab520ceb9c0ec27389b9692a7968d7e7cad4d2ecd75e45';

try {
  const key = statSync('sign/debug/private.pem');
  if (!key.isFile() || key.size === 0) {
    throw new Error('Missing debug private key');
  }

  const certificate = new X509Certificate(readFileSync('sign/debug/certificate.pem'));
  const publicKey = certificate.publicKey.export({ format: 'der', type: 'spki' });
  if (createHash('sha256').update(publicKey).digest('hex') === exampleKeyHash) {
    throw new Error('Example signing certificate');
  }
} catch {
  console.error('Provide your own debug signing pair in sign/debug/private.pem and sign/debug/certificate.pem.');
  process.exitCode = 1;
}
