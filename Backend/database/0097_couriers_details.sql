ALTER TABLE "couriers" ADD COLUMN "contact_name" varchar(120);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "address_line" varchar(300);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "governorate" varchar(40);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "commercial_registration" varchar(60);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "trade_licence" varchar(60);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "licence_expires_on" date;--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "areas" text[];--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "vehicles" text[];--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "work_days" text[];--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "works_from" time;--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "works_until" time;--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "collects_cash" boolean DEFAULT true NOT NULL;--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "cash_limit" numeric(12, 3);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "payout_iban" varchar(34);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "payout_account_name" varchar(160);--> statement-breakpoint
ALTER TABLE "couriers" ADD COLUMN "notes" varchar(1000);--> statement-breakpoint
ALTER TABLE "couriers" ADD CONSTRAINT "couriers_vehicles_known" CHECK ("couriers"."vehicles" <@ ARRAY['bike','car','van','truck']::text[]);--> statement-breakpoint
ALTER TABLE "couriers" ADD CONSTRAINT "couriers_areas_known" CHECK ("couriers"."areas" <@ ARRAY['capital','hawalli','farwaniya','ahmadi','jahra','mubarak-al-kabeer']::text[]);--> statement-breakpoint
ALTER TABLE "couriers" ADD CONSTRAINT "couriers_work_days_known" CHECK ("couriers"."work_days" <@ ARRAY['sun','mon','tue','wed','thu','fri','sat']::text[]);