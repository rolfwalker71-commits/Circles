function required(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`Umgebungsvariable ${name} fehlt`);
  return value;
}

export interface Config {
  port: number;
  adminPassword: string;
  publicUrl: string;
  circleName: string;
  retentionDays: number;
  inviteHours: number;
}

export function loadConfig(): Config {
  const adminPassword = required("ADMIN_PASSWORD");
  if (adminPassword.length < 12) throw new Error("ADMIN_PASSWORD muss mindestens 12 Zeichen lang sein");
  const retentionDays = Number(process.env.RETENTION_DAYS || 30);
  if (!Number.isInteger(retentionDays) || retentionDays < 1) throw new Error("RETENTION_DAYS muss eine ganze Zahl ab 1 sein");
  return {
    port: Number(process.env.PORT || 5454),
    adminPassword,
    publicUrl: (process.env.PUBLIC_URL || "http://localhost:5454").replace(/\/+$/, ""),
    circleName: process.env.CIRCLE_NAME || "Familie",
    retentionDays,
    inviteHours: Number(process.env.INVITE_HOURS || 24),
  };
}
