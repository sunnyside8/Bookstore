# Bookstore: A Plain-Language Overview

The Bookstore is the engine behind an online bookshop. Shoppers browse, search and buy books, and shop
staff look after the shelves, the categories and the orders. This page explains what it does in everyday
words. The technical details are in the [README](README.md).

## In a nutshell

Think of the Bookstore as two parts working together:

- **The shop itself.** This is what customers and staff use every day, through a website or an app built
  on top of it.
- **The setup crew.** This is a separate helper that prepares the shop's records before opening: it
  creates the first manager account and the starting categories. It runs, does its job and steps away.

| Who | What they can do |
| --- | --- |
| Visitor (not signed in) | Look at books and categories, and search the catalogue |
| Customer | Everything a visitor can do, plus keep a cart, place orders and see their own order history |
| Shop manager (admin) | Add, change and remove books and categories, see every order and move orders along |

## Accounts, roles and profiles

Anyone can sign up with an email and a password, and they always join as a customer. Nobody can make
themselves a manager by signing up: the first manager account is created by the setup crew.

- **Signing in** gives the person a digital pass, a bit like a wristband at an event. They show it with
  every request, and the shop checks it each time.
- **The pass is re-checked against the shop's records every time.** If an account is removed or a manager
  loses their role, the change applies straight away, not at the next sign-in.
- **Profile.** Customers can see and edit their name, phone number and address. They can only change
  their own details.
- **Changing the password** asks for the old one first. It also cancels every pass handed out before, so
  any other device that was signed in has to sign in again.
- **Emails are treated the same whatever the capitals**, so Anna@Example.com and anna@example.com are one
  account, and the same email can't be registered twice.

## Books, categories and search

Managers keep the catalogue up to date. Everyone, even visitors who haven't signed in, can browse and
search it.

**Each book has:** a title, an author, a description, a release date, a price, the number of copies in
stock, a category and a cover picture.

**Managers can:**

- Add, change and remove books. When they edit a book, they only fill in what changes and everything
  else stays as it was.
- Never add the same edition twice. Two books with the same title, author and release date are treated
  as one edition, whatever the capitals or extra spaces.
- Create, rename and remove categories. The shop starts with 10 common ones (Fiction, Fantasy, Science
  Fiction and so on). Two categories can't share a name, whatever the capitals. A category that still has
  books in it can't be removed, so no book is left without a home.
- Remove a book safely. It disappears from every shopper's cart, but past orders still show it as it was
  when it was bought.

**Shoppers can search and filter by** any word in the title or author, title on its own, author on its
own, one or more categories, price range (for example, between 10 and 25), and only books in stock or only sold-out books.
Filters can be combined.

Results come back a page at a time, up to 100 books per page, and can be sorted, for example cheapest
first. Prices are handled as exact money amounts, so sorting and price ranges are always correct.

## The shopping cart

Every customer has one cart. They can add books, change how many copies they want, remove a book or empty
the whole cart. The cart always shows today's prices, a subtotal for each line and the total.

- **Adding a book that's already in the cart** increases the number of copies; it doesn't create a second
  line.
- **You can't hold more copies than the shop has.** The copies already in the cart count too: with 48 in
  stock and 48 already in the cart, adding one more is refused. Up to 100 copies of one book fit in a cart.
- **Adding to the cart doesn't take copies off the shelf.** Copies are only set aside when the order is
  placed, so several customers can have the same book in their carts at once.

**The cart is kept close at hand.** Like a shop assistant who keeps your basket at the counter, the shop
keeps a quick-access copy of each cart for 30 minutes after it was last used. Every change is still written
to the shop's records first, so nothing is lost, and the same cart shows on every device.

- **Out-of-date copies fix themselves.** If the cart changes somewhere else (for example a manager removes
  a book), the shop notices the copy is old, fetches the fresh one and carries on.
- **It's only a convenience.** If the quick-access copy is unavailable, the cart is read from the records
  and works exactly the same, a little slower.

## Orders and their journey

A customer checks out their cart in one step, and the books are set aside for them right away. A
customer can only check out when their cart has something in it. They can give a delivery address or use
the one in their profile.

```mermaid
flowchart LR
    placed["Order placed<br/>from the cart"] --> pending["Pending<br/>waiting to ship"]
    pending --> shipped["Shipped<br/>on its way"]
    shipped --> delivered["Delivered<br/>with the customer"]
    pending -- "customer or manager" --> cancelled["Cancelled<br/>copies go back in stock"]
    shipped -- "manager only" --> cancelled
```

A customer can cancel their own order while it's waiting to ship. After it has shipped, only a manager
can cancel it. Cancelling always puts the copies back in stock.

- **Stock is never oversold and never drops below zero.** If two people try to buy the last copy at the
  same moment, only one gets it. If one book in an order has run out, the whole order is cancelled
  automatically and the customer's cart is restored as it was.
- **No double orders.** Pressing "buy" twice by accident creates only one order.
- **Orders remember what was bought.** Each order keeps the title, author and price at the time of
  purchase, so later price changes or removed books don't change a customer's history.
- **Order history.** Customers see their own orders, newest first, and can filter by status. Managers see
  every order and can filter by status or by customer.

**Updates from the warehouse and the courier.** Besides managers, the warehouse and delivery companies can
send status updates automatically, such as "shipped, tracking number 1Z…" or "delivered". The order keeps a
full history of every change: when it happened, who sent it, and any tracking number or note.

- **A message that arrives late can't move an order backwards.** If "delivered" arrives before
  "shipped", the order stays delivered; the late message only adds its tracking number.
- **A message sent twice counts once.**
- **A message that makes no sense** (for example "shipped" for a cancelled order) is set aside for a
  person to look at, and the order is left alone.

## Behind the scenes

- **The setup crew runs each step only once.** It remembers what it has already done, so running it again
  is harmless. New changes to the shop's records are added as new steps, never by editing old ones.
- **Automatic tests** check the cart, orders, the full shopping journey and the setup steps on every
  change.
- **Releases are automatic.** Every change is built and tested. When the setup crew has new steps, they run
  before the updated shop goes live. If a step fails, the shop isn't updated.

## Things to improve

- [ ] **More than one category per book.** At the moment each book belongs to only one category. Many
  books fit several, for example a novel that is both Fantasy and Young Adult. Books should have a list of
  categories, so they show up under each one when shoppers filter.
    - Managers pick one or more categories when they add or edit a book.
    - Filtering by a category finds every book that includes it.
    - A category can only be removed once no book lists it.
    - Books already in the shop move over automatically: their current category becomes the first one in
      their list.
- [ ] **A clearer message when the cart is full for a book.** Today it says "Only 48 copies of … in stock",
  even when those 48 are already in the customer's cart. It should say so: "You already have 48 in your
  cart; only 48 are in stock."
- [ ] **All wording in one place.** Messages such as "This email is already registered" are being moved
  into a few shared lists, so wording can be changed in one place and stays consistent everywhere.
