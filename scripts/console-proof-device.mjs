// ADB's ANDROID_SERIAL does not select a device in a fresh browser session.
export async function selectProofDevice(page, serial = process.env.ANDROID_SERIAL) {
  if (!serial) return;
  await page.waitForFunction(value =>
    Array.from(document.querySelectorAll('#devicePicker option')).some(option =>
      option.value === value && !option.disabled
    ), serial, { timeout: 30_000 });
  if (await page.inputValue('#devicePicker') !== serial) {
    await page.selectOption('#devicePicker', serial);
    // The picker changes synchronously, but Open app belongs to the subsequent
    // connection response. Clicking earlier just opens the picker again.
    await page.waitForFunction(value =>
      window.FixThisConsoleDebug?.getState().connection.current?.selectedDevice?.serial === value,
      serial, { timeout: 30_000 });
  }
}
