import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';

import { exportMyData } from './profileApi';

/**
 * "Download my data": fetches the export, writes it to a temporary file, and opens the share sheet
 * so the user can save or send it. The temporary file is deleted afterwards, because it holds
 * personal data.
 *
 * @param today used in the file name; tests pass their own
 * @throws ApiFailure if the export cannot be loaded; Error if sharing is not available
 */
export async function shareMyData(today: Date = new Date()): Promise<void> {
  if (!(await Sharing.isAvailableAsync())) {
    throw new Error('Sharing is not available on this device.');
  }
  const data = await exportMyData();
  const file = new File(Paths.cache, `liftboard-data-${today.toISOString().slice(0, 10)}.json`);
  if (file.exists) {
    file.delete();
  }
  file.create();
  file.write(JSON.stringify(data, null, 2));
  try {
    await Sharing.shareAsync(file.uri, {
      mimeType: 'application/json',
      UTI: 'public.json',
      dialogTitle: 'Your LiftBoard data',
    });
  } finally {
    file.delete();
  }
}
