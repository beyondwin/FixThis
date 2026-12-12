// Wait for the browser to reflect the requested device, including a preselected serial.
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

async function readyDiagnostics(page) {
  return await page.evaluate(() => {
    const card = document.getElementById("connectionCard");
    const image = document.getElementById("snapshotImage");
    return {
      connectionState: card?.dataset.connectionState || null,
      connectionText: card?.textContent?.replace(/\s+/g, " ").trim() || null,
      imagePresent: Boolean(image),
      imageComplete: Boolean(image?.complete),
      naturalWidth: image?.naturalWidth || 0,
      naturalHeight: image?.naturalHeight || 0,
      error: document.getElementById("error")?.textContent || null,
    };
  });
}

async function ensurePreviewImage(page, timeoutMs = 90_000) {
  const deadline = Date.now() + timeoutMs;
  let nextCaptureAt = 0;
  while (Date.now() < deadline) {
    const state = await page.evaluate(canRequest => {
      const image = document.getElementById("snapshotImage");
      if (image?.complete && image.naturalWidth > 0 && image.naturalHeight > 0) return "ready";
      const action = document.getElementById("connectionPrimaryAction");
      if (canRequest && action?.dataset.connectionAction === "CAPTURE" && !action.disabled) {
        action.click();
        return "requested";
      }
      return "waiting";
    }, Date.now() >= nextCaptureAt);
    if (state === "ready") return;
    if (state === "requested") nextCaptureAt = Date.now() + 2_000;
    await page.waitForTimeout(500);
  }
  throw new Error("Preview image did not become ready");
}

export async function waitForReadyConsole(page) {
  await page.waitForSelector("#connectionPrimaryAction", { timeout: 60_000 });
  await selectProofDevice(page);
  const connectionState = await page.getAttribute("#connectionCard", "data-connection-state");
  if (connectionState !== "ready") {
    await page.evaluate(() => document.getElementById("connectionPrimaryAction")?.click());
  }
  try {
    await page.waitForFunction(
      () => document.getElementById("connectionCard")?.dataset.connectionState === "ready",
      undefined,
      { timeout: 60_000 },
    );
    await ensurePreviewImage(page);
  } catch (error) {
    throw new Error(`Console did not reach ready preview state: ${error.message}; diagnostics=${JSON.stringify(await readyDiagnostics(page))}`);
  }
}
