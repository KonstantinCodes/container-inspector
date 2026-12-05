<?php

/*
 * Adds a small but realistic app layer on top of the full "webapp" Symfony install plus
 * API Platform, so the container looks like a real project: Doctrine entities exposed as
 * API resources, repositories, a Messenger message + handler, a security voter, an event
 * listener, a scheduled task, a Twig extension, a console command and a controller.
 *
 * Usage: php bin/generate.php
 * Then:  php -d memory_limit=-1 bin/console cache:clear
 */

$src = dirname(__DIR__).'/src';

$entities = ['Product', 'Order', 'Customer', 'Invoice', 'Shipment'];
$files = [];

foreach ($entities as $entity) {
    $files["Entity/$entity"] = <<<PHP
        namespace App\Entity;

        use ApiPlatform\Metadata\ApiResource;
        use App\Repository\\{$entity}Repository;
        use Doctrine\ORM\Mapping as ORM;

        #[ORM\Entity(repositoryClass: {$entity}Repository::class)]
        #[ApiResource]
        class $entity
        {
            #[ORM\Id]
            #[ORM\GeneratedValue]
            #[ORM\Column]
            public ?int \$id = null;

            #[ORM\Column(length: 255)]
            public string \$name = '';
        }
        PHP;
    $files["Repository/{$entity}Repository"] = <<<PHP
        namespace App\Repository;

        use App\Entity\\$entity;
        use Doctrine\Bundle\DoctrineBundle\Repository\ServiceEntityRepository;
        use Doctrine\Persistence\ManagerRegistry;

        /** @extends ServiceEntityRepository<$entity> */
        class {$entity}Repository extends ServiceEntityRepository
        {
            public function __construct(ManagerRegistry \$registry)
            {
                parent::__construct(\$registry, $entity::class);
            }
        }
        PHP;
}

$files['Message/SendInvoice'] = <<<'PHP'
    namespace App\Message;

    final class SendInvoice
    {
        public function __construct(public readonly int $invoiceId)
        {
        }
    }
    PHP;
$files['MessageHandler/SendInvoiceHandler'] = <<<'PHP'
    namespace App\MessageHandler;

    use App\Message\SendInvoice;
    use App\Repository\InvoiceRepository;
    use Psr\Log\LoggerInterface;
    use Symfony\Component\Mailer\MailerInterface;
    use Symfony\Component\Messenger\Attribute\AsMessageHandler;

    #[AsMessageHandler]
    final class SendInvoiceHandler
    {
        public function __construct(
            private readonly InvoiceRepository $invoices,
            private readonly MailerInterface $mailer,
            private readonly LoggerInterface $logger,
        ) {
        }

        public function __invoke(SendInvoice $message): void
        {
        }
    }
    PHP;
$files['Security/OrderVoter'] = <<<'PHP'
    namespace App\Security;

    use App\Entity\Order;
    use Symfony\Component\Security\Core\Authentication\Token\TokenInterface;
    use Symfony\Component\Security\Core\Authorization\Voter\Vote;
    use Symfony\Component\Security\Core\Authorization\Voter\Voter;

    /** @extends Voter<string, Order> */
    final class OrderVoter extends Voter
    {
        protected function supports(string $attribute, mixed $subject): bool
        {
            return $subject instanceof Order;
        }

        protected function voteOnAttribute(string $attribute, mixed $subject, TokenInterface $token, ?Vote $vote = null): bool
        {
            return true;
        }
    }
    PHP;
$files['EventListener/OrderPlacedListener'] = <<<'PHP'
    namespace App\EventListener;

    use App\Repository\OrderRepository;
    use Symfony\Component\EventDispatcher\Attribute\AsEventListener;
    use Symfony\Component\HttpKernel\Event\RequestEvent;
    use Symfony\Component\Messenger\MessageBusInterface;

    #[AsEventListener]
    final class OrderPlacedListener
    {
        public function __construct(
            private readonly OrderRepository $orders,
            private readonly MessageBusInterface $bus,
        ) {
        }

        public function __invoke(RequestEvent $event): void
        {
        }
    }
    PHP;
$files['Scheduler/NightlyReportTask'] = <<<'PHP'
    namespace App\Scheduler;

    use App\Repository\InvoiceRepository;
    use Symfony\Component\Scheduler\Attribute\AsCronTask;

    #[AsCronTask('0 3 * * *')]
    final class NightlyReportTask
    {
        public function __construct(private readonly InvoiceRepository $invoices)
        {
        }

        public function __invoke(): void
        {
        }
    }
    PHP;
$files['Twig/PriceExtension'] = <<<'PHP'
    namespace App\Twig;

    use Twig\Attribute\AsTwigFilter;

    final class PriceExtension
    {
        #[AsTwigFilter('price')]
        public function formatPrice(float $amount): string
        {
            return number_format($amount, 2);
        }
    }
    PHP;
$files['Command/ImportProductsCommand'] = <<<'PHP'
    namespace App\Command;

    use App\Repository\ProductRepository;
    use Doctrine\ORM\EntityManagerInterface;
    use Symfony\Component\Console\Attribute\AsCommand;
    use Symfony\Component\Console\Command\Command;

    #[AsCommand('app:import-products')]
    final class ImportProductsCommand
    {
        public function __construct(
            private readonly ProductRepository $products,
            private readonly EntityManagerInterface $entityManager,
        ) {
        }

        public function __invoke(): int
        {
            return Command::SUCCESS;
        }
    }
    PHP;
$files['Controller/ShopController'] = <<<'PHP'
    namespace App\Controller;

    use App\Repository\CustomerRepository;
    use App\Repository\ProductRepository;
    use Symfony\Bundle\FrameworkBundle\Controller\AbstractController;
    use Symfony\Component\HttpFoundation\Response;
    use Symfony\Component\Routing\Attribute\Route;

    final class ShopController extends AbstractController
    {
        public function __construct(
            private readonly ProductRepository $products,
            private readonly CustomerRepository $customers,
        ) {
        }

        #[Route('/shop', name: 'shop')]
        public function index(): Response
        {
            return new Response('shop');
        }
    }
    PHP;

foreach ($files as $relative => $code) {
    $path = "$src/$relative.php";
    if (!is_dir(dirname($path))) {
        mkdir(dirname($path), 0777, true);
    }
    $code = preg_replace('/^    /m', '', $code);
    file_put_contents($path, "<?php\n\n// Generated by bin/generate.php - do not edit\n\n$code\n");
}

echo 'Wrote '.count($files)." app classes.\n";
