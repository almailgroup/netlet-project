CREATE TABLE "auto_purchase_items" (
	"id" serial PRIMARY KEY NOT NULL,
	"plan_id" integer NOT NULL,
	"variant_id" integer,
	"product_id" integer,
	"product_title" varchar(255) NOT NULL,
	"variant_title" varchar(255),
	"quantity" smallint NOT NULL,
	"price_ceiling" numeric(12, 3) NOT NULL,
	"position" smallint DEFAULT 0 NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "auto_purchase_items_quantity" CHECK ("auto_purchase_items"."quantity" between 1 and 20)
);
--> statement-breakpoint
CREATE TABLE "auto_purchase_runs" (
	"id" serial PRIMARY KEY NOT NULL,
	"plan_id" integer NOT NULL,
	"due_at" timestamp with time zone NOT NULL,
	"ran_at" timestamp with time zone DEFAULT now() NOT NULL,
	"outcome" varchar(16) NOT NULL,
	"order_id" integer,
	"skipped" jsonb DEFAULT '[]'::jsonb NOT NULL,
	CONSTRAINT "auto_purchase_runs_outcome_known" CHECK ("auto_purchase_runs"."outcome" in ('placed', 'partial', 'skipped', 'refused'))
);
--> statement-breakpoint
CREATE TABLE "auto_purchases" (
	"id" serial PRIMARY KEY NOT NULL,
	"user_id" integer NOT NULL,
	"name" varchar(80),
	"repeat" varchar(12) NOT NULL,
	"run_hour" smallint NOT NULL,
	"anchor_day" smallint NOT NULL,
	"next_run_at" timestamp with time zone,
	"address_id" integer,
	"status" varchar(12) DEFAULT 'active' NOT NULL,
	"paused_reason" varchar(24),
	"last_run_at" timestamp with time zone,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "auto_purchases_repeat_known" CHECK ("auto_purchases"."repeat" in ('once', 'daily', 'weekly', 'biweekly', 'monthly')),
	CONSTRAINT "auto_purchases_status_known" CHECK ("auto_purchases"."status" in ('active', 'paused', 'done')),
	CONSTRAINT "auto_purchases_hour" CHECK ("auto_purchases"."run_hour" between 0 and 23),
	CONSTRAINT "auto_purchases_day" CHECK ("auto_purchases"."anchor_day" between 1 and 31)
);
--> statement-breakpoint
ALTER TABLE "auto_purchase_items" ADD CONSTRAINT "auto_purchase_items_plan_id_auto_purchases_id_fk" FOREIGN KEY ("plan_id") REFERENCES "public"."auto_purchases"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchase_items" ADD CONSTRAINT "auto_purchase_items_variant_id_product_variants_id_fk" FOREIGN KEY ("variant_id") REFERENCES "public"."product_variants"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchase_items" ADD CONSTRAINT "auto_purchase_items_product_id_products_id_fk" FOREIGN KEY ("product_id") REFERENCES "public"."products"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchase_runs" ADD CONSTRAINT "auto_purchase_runs_plan_id_auto_purchases_id_fk" FOREIGN KEY ("plan_id") REFERENCES "public"."auto_purchases"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchase_runs" ADD CONSTRAINT "auto_purchase_runs_order_id_orders_id_fk" FOREIGN KEY ("order_id") REFERENCES "public"."orders"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchases" ADD CONSTRAINT "auto_purchases_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "auto_purchases" ADD CONSTRAINT "auto_purchases_address_id_customer_addresses_id_fk" FOREIGN KEY ("address_id") REFERENCES "public"."customer_addresses"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE UNIQUE INDEX "auto_purchase_items_one_variant" ON "auto_purchase_items" USING btree ("plan_id","variant_id");--> statement-breakpoint
CREATE UNIQUE INDEX "auto_purchase_runs_one_per_slot" ON "auto_purchase_runs" USING btree ("plan_id","due_at");--> statement-breakpoint
CREATE INDEX "auto_purchases_due_idx" ON "auto_purchases" USING btree ("next_run_at") WHERE "auto_purchases"."status" = 'active';--> statement-breakpoint
CREATE INDEX "auto_purchases_user_idx" ON "auto_purchases" USING btree ("user_id","id");