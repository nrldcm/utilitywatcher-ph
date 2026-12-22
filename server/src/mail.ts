import nodemailer from 'nodemailer';
import type { Config } from './config.ts';

export interface Mailer { sendCode(to: string, code: string, minutes: number): Promise<void> }

export function createMailer(cfg: Config): Mailer {
  // Development only: loadConfig refuses to start production without SMTP.
  if (!cfg.SMTP_URL) return { sendCode: async (to, code) => console.log(`[dev mail] login code for ${to}: ${code}`) };
  const smtp = nodemailer.createTransport(cfg.SMTP_URL);
  return {
    async sendCode(to, code, minutes) {
      await smtp.sendMail({
        from: cfg.MAIL_FROM, to, subject: `${code} is your UtilityWatcher code`,
        text: `Your UtilityWatcher PH code is ${code}\n\nIt works once and expires in ${minutes} minutes. If you did not ask for it, ignore this email.`,
      });
    },
  };
}
